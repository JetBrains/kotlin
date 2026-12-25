/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <thread>
#include <vector>

#include "gtest/gtest.h"

#include "Clock.hpp"
#include "Porting.h"
#include "porting/Clock.hpp"
#include "porting/ThreadExit.hpp"
#include "porting/ThreadId.hpp"

using namespace kotlin;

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
                },
                &calls);
        EXPECT_FALSE(konan::isOnThreadExitNotSetOrAlreadyStarted());
    }).join();
    EXPECT_EQ(calls, (std::vector<int>{2, 1}));
}
