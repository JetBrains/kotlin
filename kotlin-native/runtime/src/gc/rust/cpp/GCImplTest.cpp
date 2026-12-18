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

#ifdef KONAN_RUST_CMS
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
        // The only roots are external. Neither raw pointer is on a shadow stack.
        auto* first = AllocateObject(thread).header();
        auto* second = AllocateObject(thread).header();
        auto* registered = mm::createRetainedExternalRCRef(first);
        auto* unattached = mm::createRetainedExternalRCRef(second);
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
            std::thread([unattached] {
                mm::releaseExternalRCRef(unattached);
                mm::disposeExternalRCRef(unattached);
            }).join();
            gc.WaitFinalizers(epoch);
        }
        EXPECT_THAT(Alive(thread), testing::UnorderedElementsAre(first, second));
        mm::GlobalData::Instance().gcScheduler().scheduleAndWaitFinalized();
        EXPECT_THAT(Alive(thread), testing::IsEmpty());
    });
}

REGISTER_TYPED_TEST_SUITE_WITH_LISTS(
        TracingGCTest, TRACING_GC_TEST_LIST, ReplaceSnapshotEdgeAfterInitialPause, ReleaseExternalRootsDuringConcurrentScan);
INSTANTIATE_TYPED_TEST_SUITE_P(RustCMS, TracingGCTest, RustGCTest);
#else
REGISTER_TYPED_TEST_SUITE_WITH_LISTS(TracingGCTest, TRACING_GC_TEST_LIST);
INSTANTIATE_TYPED_TEST_SUITE_P(Rust, TracingGCTest, RustGCTest);
REGISTER_TYPED_TEST_SUITE_WITH_LISTS(STWMarkGCTest, STW_MARK_GC_TEST_LIST);
INSTANTIATE_TYPED_TEST_SUITE_P(Rust, STWMarkGCTest, RustGCTest);
#endif
