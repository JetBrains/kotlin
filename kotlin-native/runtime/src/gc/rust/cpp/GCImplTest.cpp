/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "GCImpl.hpp"

#include "gmock/gmock.h"
#include "gtest/gtest.h"

#include "ExternalRCRef.hpp"
#include "gc/TracingGCTest.hpp"
#include "mm/GlobalData.hpp"

using namespace kotlin;

namespace {

struct RustGCTest {
    ~RustGCTest() {
        mm::GlobalsRegistry::Instance().ClearForTests();
        mm::ExternalRCRefRegistry::instance().clearForTests();
        mm::GlobalData::Instance().gc().ClearForTests();
        mm::GlobalData::Instance().allocator().clearForTests();
    }

    void SetUp() {}
};

} // namespace

TYPED_TEST_P(TracingGCTest, DumpDuringCollection) {
    RunInNewThread([](mm::ThreadData& thread) {
        StackObjectHolder root(thread);
        auto& gc = mm::GlobalData::Instance().gc();
        auto epoch = gc.Schedule();
        // The collector holds the lock and cannot finish suspending until
        // this mutator publishes native state while waiting for the lock.
        while (!mm::IsThreadSuspensionRequested()) {
            std::this_thread::yield();
        }
        // A bad descriptor exercises cleanup after the dump takes its own
        // pause. A later GC must still acquire the lock and scan our stack.
        EXPECT_FALSE(Kotlin_native_runtime_Debugging_dumpMemoryWithOptions(nullptr, -1, true));
        EXPECT_EQ(thread.state(), ThreadState::kRunnable);
        EXPECT_FALSE(mm::IsThreadSuspensionRequested());
        {
            ThreadStateGuard guard(ThreadState::kNative);
            gc.WaitFinalizers(epoch);
        }
        mm::GlobalData::Instance().gcScheduler().scheduleAndWaitFinalized();
        EXPECT_THAT(Alive(thread), testing::UnorderedElementsAre(root.header()));
    });
}

#ifdef KONAN_RUST_CMS
TYPED_TEST_P(TracingGCTest, CoalesceRequestsUntilSnapshot) {
    RunInNewThread([](mm::ThreadData& thread) {
        auto& gc = mm::GlobalData::Instance().gc();
        auto first = gc.Schedule();
        // Keep this mutator runnable until the second request has joined
        // the first. The collector cannot take its snapshot in the meantime.
        while (!mm::IsThreadSuspensionRequested()) {
            std::this_thread::yield();
        }
        EXPECT_EQ(gc.Schedule(), first);
        std::thread finished([&] { gc.WaitFinished(first); });
        std::thread finalized([&] { gc.WaitFinalizers(first); });

        mm::safePoint(thread);
        // A request after the snapshot must schedule a fresh collection,
        // even if marking or sweeping the old one is still in progress.
        auto second = gc.Schedule();
        EXPECT_EQ(second, first + 1);
        {
            ThreadStateGuard guard(ThreadState::kNative);
            gc.WaitFinalizers(second);
            finished.join();
            finalized.join();
            // Both predicates must also accept an already completed epoch.
            gc.WaitFinished(first);
            gc.WaitFinalizers(first);
        }
    });
}

TYPED_TEST_P(TracingGCTest, ReplaceSnapshotEdgeAfterInitialPause) {
    RunInNewThread([](mm::ThreadData& thread) {
        StackObjectHolder root(thread);
        auto* child = AllocateObject(thread).header();
        root->field1 = child;
        auto& gc = mm::GlobalData::Instance().gc();
        auto epoch = gc.Schedule();
        // Stay runnable until the first pause is requested, then mutate as
        // soon as the collector has taken the snapshot.
        while (!mm::IsThreadSuspensionRequested()) {
            std::this_thread::yield();
        }
        mm::safePoint(thread);
        auto* replacement = AllocateObject(thread).header();
        root->field1 = replacement;
        {
            ThreadStateGuard guard(ThreadState::kNative);
            gc.WaitFinalizers(epoch);
        }
        EXPECT_THAT(Alive(thread), testing::UnorderedElementsAre(root.header(), child, replacement));
        mm::GlobalData::Instance().gcScheduler().scheduleAndWaitFinalized();
        EXPECT_THAT(Alive(thread), testing::UnorderedElementsAre(root.header(), replacement));
    });
}

TYPED_TEST_P(TracingGCTest, ReleaseExternalRootsDuringConcurrentScan) {
    RunInNewThread([](mm::ThreadData& thread) {
        // The only roots are external. No raw pointer is on a shadow stack.
        auto* first = AllocateObject(thread).header();
        auto* second = AllocateObject(thread).header();
        auto* third = AllocateObject(thread).header();
        auto* registered = mm::createRetainedExternalRCRef(first);
        auto* unattached = mm::createRetainedExternalRCRef(second);
        auto* native = mm::createRetainedExternalRCRef(third);
        auto& gc = mm::GlobalData::Instance().gc();
        auto epoch = gc.Schedule();
        while (!mm::IsThreadSuspensionRequested()) {
            std::this_thread::yield();
        }
        mm::safePoint(thread);
        mm::releaseExternalRCRef(registered);
        mm::disposeExternalRCRef(registered);
        {
            ThreadStateGuard guard(ThreadState::kNative);
            mm::releaseExternalRCRef(native);
            mm::disposeExternalRCRef(native);
            EXPECT_EQ(thread.state(), ThreadState::kNative);
            std::thread([unattached] {
                mm::releaseExternalRCRef(unattached);
                mm::disposeExternalRCRef(unattached);
            }).join();
            gc.WaitFinalizers(epoch);
        }
        EXPECT_THAT(Alive(thread), testing::UnorderedElementsAre(first, second, third));
        mm::GlobalData::Instance().gcScheduler().scheduleAndWaitFinalized();
        EXPECT_THAT(Alive(thread), testing::IsEmpty());
    });
}

REGISTER_TYPED_TEST_SUITE_WITH_LISTS(
        TracingGCTest, TRACING_GC_TEST_LIST, DumpDuringCollection, CoalesceRequestsUntilSnapshot, ReplaceSnapshotEdgeAfterInitialPause,
        ReleaseExternalRootsDuringConcurrentScan);
INSTANTIATE_TYPED_TEST_SUITE_P(RustCMS, TracingGCTest, RustGCTest);
#else
REGISTER_TYPED_TEST_SUITE_WITH_LISTS(TracingGCTest, TRACING_GC_TEST_LIST, DumpDuringCollection);
INSTANTIATE_TYPED_TEST_SUITE_P(Rust, TracingGCTest, RustGCTest);
REGISTER_TYPED_TEST_SUITE_WITH_LISTS(STWMarkGCTest, STW_MARK_GC_TEST_LIST);
INSTANTIATE_TYPED_TEST_SUITE_P(Rust, STWMarkGCTest, RustGCTest);
#endif
