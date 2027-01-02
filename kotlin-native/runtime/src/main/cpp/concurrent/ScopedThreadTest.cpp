/*
 * Copyright 2010-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "concurrent/ScopedThread.hpp"

#include <array>
#include <atomic>
#include <cstring>
#if KONAN_MSVC
#include <windows.h>
#else
#include <pthread.h>
#endif
#include <type_traits>

#include "gmock/gmock.h"
#include "gtest/gtest.h"

#include "Format.h"
#include "KAssert.h"

using namespace kotlin;

namespace {

#if KONAN_MSVC
std::string currentThreadName() {
    using GetThreadDescriptionFn = HRESULT(WINAPI*)(HANDLE, PWSTR*);
    static const auto getThreadDescription = []() -> GetThreadDescriptionFn {
        HMODULE kernel32 = GetModuleHandleW(L"kernel32.dll");
        return kernel32 ? reinterpret_cast<GetThreadDescriptionFn>(GetProcAddress(kernel32, "GetThreadDescription")) : nullptr;
    }();
    RuntimeAssert(getThreadDescription != nullptr, "GetThreadDescription is unavailable");
    PWSTR description = nullptr;
    HRESULT hr = getThreadDescription(GetCurrentThread(), &description);
    RuntimeAssert(SUCCEEDED(hr), "failed to get thread name: 0x%08lx\n", static_cast<unsigned long>(hr));
    if (description == nullptr) {
        return "";
    }
    int length = WideCharToMultiByte(CP_UTF8, 0, description, -1, nullptr, 0, nullptr, nullptr);
    std::string result;
    if (length > 1) {
        result.resize(static_cast<size_t>(length) - 1);
        WideCharToMultiByte(CP_UTF8, 0, description, -1, result.data(), length, nullptr, nullptr);
    }
    LocalFree(description);
    return result;
}
#else
template <size_t NAME_SIZE = 100>
std::string threadName(pthread_t thread) {
    static_assert(
            std::is_invocable_r_v<int, decltype(pthread_getname_np), pthread_t, char*, size_t>, "Invalid pthread_getname_np signature");
    std::array<char, NAME_SIZE> name;
    int result = pthread_getname_np(thread, name.data(), name.size());
    RuntimeAssert(result == 0, "failed to get thread name: %s\n", std::strerror(result));
    // Make sure name is null-terminated.
    name[name.size() - 1] = '\0';
    return std::string(name.data());
}

std::string currentThreadName() {
    return threadName(pthread_self());
}
#endif

__attribute__((format(printf, 1, 2))) std::string format(const char* format, ...) {
    std::array<char, 20> buffer;
    std::va_list args;
    va_start(args, format);
    VFormatToSpan(buffer, format, args);
    va_end(args);
    // `buffer` is guaranteed to be 0-terminated.
    return std::string(buffer.data());
}

} // namespace

TEST(ScopedThreadTest, Default) {
    // Do not check name by default, since the default may be set by the system.
    ScopedThread thread([] {});
}

TEST(ScopedThreadTest, ThreadName) {
    ScopedThread thread(ScopedThread::attributes().name("some thread"), [] { EXPECT_THAT(currentThreadName(), "some thread"); });
}

TEST(ScopedThreadTest, DynamicThreadName) {
    ScopedThread thread(
            ScopedThread::attributes().name(format("thread %d", 42)), [] { EXPECT_THAT(currentThreadName(), "thread 42"); });
}

TEST(ScopedThreadTest, EmptyThreadName) {
    ScopedThread thread(ScopedThread::attributes().name(""), [] { EXPECT_THAT(currentThreadName(), ""); });
}

TEST(ScopedThreadTest, JoinsInDestructor) {
    // Not atomic for TSAN to complain if we didn't synchronize with join.
    bool exited = false;
    {
        ScopedThread([&exited] {
            // Give a chance for the outer scope to go on.
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            exited = true;
        });
    }
    EXPECT_THAT(exited, true);
}

TEST(ScopedThreadTest, ManualJoin) {
    // Not atomic for TSAN to complain if we didn't synchronize with join.
    bool exited = false;
    ScopedThread thread([&exited] {
        // Give a chance for the outer scope to go on.
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
        exited = true;
    });
    EXPECT_THAT(thread.joinable(), true);
    thread.join();
    EXPECT_THAT(thread.joinable(), false);
    EXPECT_THAT(exited, true);
}

TEST(ScopedThreadTest, Detach) {
    std::atomic<bool> doExit = false;
    std::atomic<bool> exited = false;
    {
        ScopedThread thread([&doExit, &exited] {
            while (!doExit.load()) {}
            exited = true;
        });
        EXPECT_THAT(thread.joinable(), true);
        thread.detach();
        EXPECT_THAT(thread.joinable(), false);
    }
    EXPECT_THAT(exited.load(), false);
    doExit = true;
    while (!exited.load()) {
    }
}
