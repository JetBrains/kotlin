/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <algorithm>
#include <array>
#include <atomic>
#include <cerrno>
#include <cstdio>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>

#include "gtest/gtest.h"

#include "Clock.hpp"
#include "Porting.h"
#include "CompilerConstants.hpp"
#include "MemoryUsageInfo.hpp"
#include "porting/Clock.hpp"
#include "porting/CpuFeatures.hpp"
#include "porting/MemoryDump.hpp"
#include "porting/MemoryUsage.hpp"
#include "porting/Random.hpp"
#include "porting/StackFrame.hpp"
#include "porting/Symbols.hpp"
#include "porting/Unwind.hpp"
#include "porting/VirtualMemory.hpp"
#include "porting/ThreadExit.hpp"
#include "porting/ThreadId.hpp"
#include "porting/Threading.hpp"

using namespace kotlin;

TEST(PortingTest, DefaultCpuFeatures) {
    const auto& features = porting::cpuFeatures;
#if (defined(__x86_64__) || defined(__i386__)) && __has_builtin(__builtin_cpu_supports)
    EXPECT_EQ(features.sse41, static_cast<bool>(__builtin_cpu_supports("sse4.1")));
    EXPECT_EQ(features.avx2, static_cast<bool>(__builtin_cpu_supports("avx2")));
#else
    EXPECT_FALSE(features.sse41);
    EXPECT_FALSE(features.avx2);
#endif
#if defined(__aarch64__) && defined(__ARM_NEON)
    EXPECT_TRUE(features.neon);
#elif !defined(__ARM_NEON)
    EXPECT_FALSE(features.neon);
#endif
}

TEST(PortingTest, ClocksShareMonotonicTimeBase) {
    const auto start = porting::MonotonicTimeNanos();
    const auto nanos = konan::getTimeNanos();
    const auto micros = konan::getTimeMicros();
    const auto millis = konan::getTimeMillis();
    const auto scheduler = steady_clock::now().time_since_epoch().count();
    const auto end = porting::MonotonicTimeNanos();
    EXPECT_LE(static_cast<uint64_t>(start), nanos);
    EXPECT_LE(nanos / 1000, micros);
    EXPECT_LE(micros / 1000, millis);
    EXPECT_LE(millis, static_cast<uint64_t>(end / 1'000'000));
    auto ticks = [](int64_t value) {
        return std::chrono::duration_cast<std::chrono::steady_clock::duration>(std::chrono::nanoseconds(value)).count();
    };
    EXPECT_LE(ticks(start), static_cast<int64_t>(scheduler));
    EXPECT_LE(static_cast<int64_t>(scheduler), ticks(end));
    EXPECT_GT(porting::SystemTimeNanos(), 0);
}

TEST(PortingTest, ThreadIdIsStableAndDistinctWhileLive) {
    auto parent = konan::currentThreadId();
    std::thread([parent] {
        auto self = porting::CurrentThreadId();
        EXPECT_NE(parent, self);
        EXPECT_EQ(self, konan::currentThreadId());
    }).join();
    EXPECT_EQ(parent, porting::CurrentThreadId());
}

TEST(PortingTest, ThreadExitIsLifoAndClearsRegistrationBeforeCallbacks) {
    std::vector<int> calls;
    std::thread([&calls] {
        konan::onThreadExit(
                [](void* data) {
                    EXPECT_TRUE(porting::IsThreadExitKeyCleared());
                    static_cast<std::vector<int>*>(data)->push_back(1);
                },
                &calls);
        EXPECT_FALSE(porting::IsThreadExitKeyCleared());
        porting::OnThreadExit(
                [](void* data) {
                    EXPECT_TRUE(konan::isOnThreadExitNotSetOrAlreadyStarted());
                    static_cast<std::vector<int>*>(data)->push_back(2);
                    // A callback registered during teardown runs on a later pass.
                    porting::OnThreadExit(
                            [](void* nested) {
                                EXPECT_TRUE(porting::IsThreadExitKeyCleared());
                                static_cast<std::vector<int>*>(nested)->push_back(3);
                            },
                            data);
                    EXPECT_TRUE(porting::IsThreadExitKeyCleared());
                },
                &calls);
        EXPECT_FALSE(konan::isOnThreadExitNotSetOrAlreadyStarted());
        porting::OnRuntimeThreadFinishing();
        // The default implementation leaves callbacks to the pthread key destructor.
        EXPECT_TRUE(calls.empty());
    }).join();
    EXPECT_EQ(calls, (std::vector<int>{2, 1, 3}));
}

TEST(PortingTest, AnonymousMemoryIsZeroFilledAndWritable) {
    if (compiler::disableMmap()) GTEST_SKIP();
    constexpr size_t size = 65537;
    auto* bytes = static_cast<unsigned char*>(porting::MapAnonymousMemory(size));
    ASSERT_NE(bytes, nullptr);
    EXPECT_TRUE(std::all_of(bytes, bytes + size, [](auto byte) { return byte == 0; }));
    std::fill_n(bytes, size, 1);
    EXPECT_EQ(bytes[size - 1], 1);
    EXPECT_EQ(porting::UnmapAnonymousMemory(bytes, size), 0);
}

TEST(PortingTest, PeakMemoryIsReportedInBytes) {
    auto before = porting::PeakResidentSetSizeBytes();
    auto peak = peakResidentSetSizeBytes();
    if (before != 0 && peak != 0) EXPECT_GE(peak, before);
}

TEST(PortingTest, RandomWritesInsideRequestedSpan) {
    std::array<uint8_t, 514> bytes{};
    EXPECT_EQ(porting::FillRandomBytes(bytes.data() + 1, bytes.size() - 2), 0);
    EXPECT_EQ(bytes.front(), 0);
    EXPECT_EQ(bytes.back(), 0);
    EXPECT_TRUE(std::any_of(bytes.begin(), bytes.end(), [](auto byte) { return byte != 0; }));
}

TEST(PortingTest, ThreadHandleMatchesCreatingAndRunningThread) {
    std::mutex mutex;
    std::unique_lock lock(mutex);
    uint64_t handle = 0;
    std::thread thread([&] {
        std::lock_guard workerLock(mutex);
        EXPECT_EQ(handle, porting::CurrentThreadHandle());
    });
    handle = porting::ThreadHandleOf(thread);
    EXPECT_NE(handle, porting::CurrentThreadHandle());
    lock.unlock();
    thread.join();
}

TEST(PortingTest, UnwindRespectsBufferBounds) {
    EXPECT_EQ(porting::CaptureStackTraceInto(0, nullptr, 0), 0u);
    int sentinel;
    void* frames[] = {nullptr, &sentinel};
    ASSERT_EQ(porting::CaptureStackTraceInto(0, frames, 1), 1u);
    EXPECT_NE(frames[0], nullptr);
    EXPECT_EQ(frames[1], &sentinel);
    EXPECT_EQ(porting::CaptureStackTraceInto(10000, frames, 1), 0u);
}

TEST(PortingTest, UnknownSymbolKeepsFallback) {
    char name[] = "unknown";
    ptrdiff_t offset = 123;
    EXPECT_FALSE(porting::LookupSymbol(nullptr, name, sizeof(name), offset));
    EXPECT_STREQ(name, "unknown");
    EXPECT_EQ(offset, 123);
}

TEST(PortingTest, ReturnAddressPointsInsideCall) {
    auto* address = reinterpret_cast<void*>(0x1001);
#if KONAN_WINDOWS
    EXPECT_EQ(porting::SourceInfoAddress(address), address);
#elif KONAN_ARM32 || KONAN_ARM64
    EXPECT_EQ(porting::SourceInfoAddress(address), reinterpret_cast<void*>(0x0fff));
#else
    EXPECT_EQ(porting::SourceInfoAddress(address), reinterpret_cast<void*>(0x1000));
#endif
}

TEST(PortingTest, MemoryDumpKeepsTheOriginalFileOpen) {
    std::unique_ptr<std::FILE, decltype(&std::fclose)> file(std::tmpfile(), &std::fclose);
    if (!file) GTEST_SKIP() << "Cannot create a temporary file";
#if KONAN_WINDOWS
    int fd = _fileno(file.get());
#else
    int fd = fileno(file.get());
#endif
    auto* stream = porting::OpenMemoryDumpStream(fd);
    ASSERT_NE(stream, nullptr);
    constexpr std::array<unsigned char, 4> payload{0x00, '\n', 0x1a, 0xff};
    EXPECT_EQ(std::fwrite(payload.data(), 1, payload.size(), stream), payload.size());
    ASSERT_EQ(std::fclose(stream), 0);
    ASSERT_EQ(std::fseek(file.get(), 0, SEEK_SET), 0);
    std::array<unsigned char, payload.size()> data{};
    EXPECT_EQ(std::fread(data.data(), 1, data.size(), file.get()), data.size());
    EXPECT_EQ(data, payload);
    EXPECT_EQ(std::fgetc(file.get()), EOF);
}

TEST(PortingTest, MemoryDumpReportsInvalidDescriptor) {
    errno = 0;
    auto* stream = porting::OpenMemoryDumpStream(-1);
    int error = errno;
    EXPECT_EQ(stream, nullptr);
    EXPECT_EQ(error, EBADF);
}

TEST(PortingTest, ConcurrentSymbolLookup) {
    // A local function forces the executable symbol-table fallback on ELF.
    const auto* address = reinterpret_cast<const void*>(+[] {});
    struct Lookup {
        char name[256] = "unknown";
        ptrdiff_t offset = -1;
        bool found = false;
    };
    std::array<Lookup, 8> lookups;
    std::atomic<size_t> ready{0};
    std::vector<std::thread> threads;
    for (auto& result : lookups) {
        threads.emplace_back([&] {
            ++ready;
            while (ready != lookups.size()) std::this_thread::yield();
            result.found = porting::LookupSymbol(address, result.name, sizeof(result.name), result.offset);
        });
    }
    for (auto& thread : threads) thread.join();
    for (const auto& result : lookups) {
        EXPECT_EQ(result.found, lookups.front().found);
        EXPECT_STREQ(result.name, lookups.front().name);
        EXPECT_EQ(result.offset, lookups.front().offset);
    }
}
