/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadRegistry.hpp"

#include "gtest/gtest.h"

#include "Porting.h"
#ifdef KONAN_RUST_RUNTIME
#include "TestSupport.hpp"
#endif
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

#ifdef KONAN_RUST_RUNTIME
TEST(ThreadRegistryTest, CompilerAndNativeViewsShareThePinnedRoots) {
    RunInNewThread([](MemoryState* memory) {
        auto* thread = mm::ThreadRegistry::Instance().CurrentThreadData();

        void* first = nullptr;
        void* second = nullptr;
        AddTLSRecord(memory, &first, 2);
        AddTLSRecord(memory, &second, 3);
        CommitTLSStorage(memory);
        auto* base = LookupTLS(&first, 0);
        EXPECT_EQ(thread->tls().Lookup(&second, 2), base + 4);
        EXPECT_EQ(LookupTLS(&first, 1), base + 1);
        EXPECT_EQ(LookupTLS(&second, 0), base + 2);

        FrameOverlay outer{}, inner{};
        auto* frame = reinterpret_cast<ObjHeader**>(&outer);
        constexpr int count = sizeof(FrameOverlay) / sizeof(ObjHeader*);
        EnterFrame(frame, 0, count);
        EXPECT_EQ(thread->shadowStack().getCurrentFrame(), &outer);
        thread->shadowStack().EnterFrame(reinterpret_cast<ObjHeader**>(&inner), 0, count);
        EXPECT_EQ(getCurrentFrame(), &inner);
        EXPECT_EQ(inner.previous, &outer);
        SetCurrentFrame(frame);
        CheckCurrentFrame(frame);
        EXPECT_EQ(thread->shadowStack().getCurrentFrame(), &outer);
        LeaveFrame(frame, 0, count);
        EXPECT_EQ(thread->shadowStack().getCurrentFrame(), nullptr);

        ClearTLS(memory);
        EXPECT_EQ(thread->tls().begin(), thread->tls().end());
    });
}

TEST(ThreadRegistryTest, StandaloneViewsDoNotOwnTheRegisteredThreadsStorage) {
    ScopedThread([] {
        auto& registry = mm::ThreadRegistry::Instance();
        auto* registered = registry.RegisterCurrentThread();
        auto* thread = registered->Get();
        int key = 0;
        thread->setState(ThreadState::kRunnable);
        thread->tls().AddRecord(&key, 2);
        thread->tls().Commit();
        auto* slot = thread->tls().Lookup(&key, 1);
        {
            mm::ThreadData local(123);
            EXPECT_EQ(123u, local.threadId());
            EXPECT_EQ(thread, registry.CurrentThreadData());
            local.tls().AddRecord(&key, 2);
            local.tls().Commit();
            EXPECT_NE(slot, local.tls().Lookup(&key, 1));
            // Both paths must also handle a caller that omits Clear().
        }
        EXPECT_EQ(slot, thread->tls().Lookup(&key, 1));
        EXPECT_EQ(nullptr, *slot);
        thread->setState(ThreadState::kNative);
        mm::ThreadRegistry::ClearCurrentThreadData();
        registry.Unregister(registered);
    });
}
#endif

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
