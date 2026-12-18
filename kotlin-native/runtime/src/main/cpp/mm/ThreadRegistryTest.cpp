/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadRegistry.hpp"

#include "gtest/gtest.h"

#include "Porting.h"
#include "concurrent/ScopedThread.hpp"
#include "mm/ThreadData.hpp"

using namespace kotlin;

TEST(ThreadRegistryTest, RegisterCurrentThread) {
    ScopedThread([]() {
        class ScopedRegistration {
        public:
            ScopedRegistration() : node(mm::ThreadRegistry::Instance().RegisterCurrentThread()) {}
            ~ScopedRegistration() { mm::ThreadRegistry::Instance().Unregister(node); }
            mm::ThreadRegistry::Node* node;
        } registration;

        auto* threadData = registration.node->Get();
        EXPECT_EQ(konan::currentThreadId(), threadData->threadId());
        EXPECT_EQ(threadData, mm::ThreadRegistry::Instance().CurrentThreadData());
    });
}

TEST(ThreadRegistryTest, NestedIterationAndReattachment) {
    ScopedThread([] {
        auto& registry = mm::ThreadRegistry::Instance();
        for (int attempt = 0; attempt < 8; ++attempt) {
            auto* node = registry.RegisterCurrentThread();
            EXPECT_EQ(node->Get(), registry.CurrentThreadData());
            {
                auto outer = registry.LockForIter();
                size_t matches = 0;
                registry.waitAllThreads([&](mm::ThreadData& thread) noexcept {
                    if (&thread == node->Get()) ++matches;
                    return true;
                });
                EXPECT_EQ(1u, matches);
                matches = 0;
                for (auto& thread : outer) {
                    if (&thread == node->Get()) ++matches;
                }
                EXPECT_EQ(1u, matches);
            }
            // Simulate exit after the current-thread TLS slot was cleared.
            mm::ThreadRegistry::ClearCurrentThreadData();
            registry.Unregister(node);
            EXPECT_FALSE(mm::ThreadRegistry::IsCurrentThreadRegistered());
            for (auto& thread : registry.LockForIter()) {
                EXPECT_NE(konan::currentThreadId(), thread.threadId());
            }
        }
    });
}
