/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include <cstdint>
#include <utility>

#include "gmock/gmock.h"
#include "gtest/gtest.h"

#include "Common.h"
#include "CompilerConstants.hpp"
#include "Memory.h"
#include "TestSupport.hpp"
#include "mm/ThreadData.hpp"
#include "mm/ThreadState.hpp"
#include "mm/ThreadSuspension.hpp"

using namespace kotlin;
using testing::AllOf;
using testing::ElementsAre;
using testing::Field;
using testing::IsEmpty;
using testing::NotNull;
using testing::SizeIs;

namespace {

// The test binary gets its scheme from test_support/cpp/CompilerGenerated.cpp: SHADOW_STACK.
// These tests need DELTA_MAIN. compiler::gcStackMapScheme() reads the variable once and caches the result,
// so it must be set before the first call. A global environment runs before any test.
class DeltaMainSchemeEnvironment : public testing::Environment {
public:
    void SetUp() override { Kotlin_gcStackMapScheme = compiler::DELTA_MAIN; }
};

[[maybe_unused]] testing::Environment* const deltaMainSchemeEnvironment =
        testing::AddGlobalTestEnvironment(new DeltaMainSchemeEnvironment);

// An anchor is the saved frame pointer and the return pc of the Kotlin function that called a switch function.
// So in these tests the expected `fp` is the frame address of the function that makes the call: the test body
// or, where a second frame is needed, a NO_INLINE helper.

// Address of the frame of the function this is inlined into.
ALWAYS_INLINE inline uint64_t* frameAddress() {
    return reinterpret_cast<uint64_t*>(__builtin_frame_address(0));
}

// Address of the frame of the function that called this one.
NO_INLINE uint64_t* callerFrameAddress() {
    return reinterpret_cast<uint64_t*>(frameAddress()[0]);
}

testing::Matcher<const mm::KotlinFrameAnchor&> anchorOfFrame(uint64_t* fp) {
    return AllOf(Field(&mm::KotlinFrameAnchor::fp, fp), Field(&mm::KotlinFrameAnchor::pc, NotNull()));
}

// Frame record of nobody. The anchor stands for the anchor of some other frame that a guard must not pop.
alignas(16) uint64_t gOtherFrame[2] = {};

mm::KotlinFrameAnchor otherAnchor() {
    return mm::KotlinFrameAnchor(gOtherFrame, &gOtherFrame[1]);
}

// Switches to Native and back from its own frame, so its anchor differs from the one of the test body.
// While native, the anchors must be the one of the outer frame and the one of this frame.
NO_INLINE void switchToNativeAndBackInNewFrame(mm::ThreadData& thread, uint64_t* outerFrame) {
    uint64_t* thisFrame = frameAddress();

    Kotlin_mm_switchThreadStateNative_delta_main();
    EXPECT_THAT(thread.frameAnchors(), ElementsAre(anchorOfFrame(outerFrame), anchorOfFrame(thisFrame)));
    Kotlin_mm_switchThreadStateRunnable_delta_main();

    // The stack grows down, so the frame of the callee is lower.
    EXPECT_LT(thisFrame, outerFrame);
}

// Returns the anchor of the caller together with the address this function returns to.
NO_INLINE mm::KotlinFrameAnchor captureAnchor(uint64_t*& returnAddress) {
    returnAddress = reinterpret_cast<uint64_t*>(__builtin_return_address(0));
    return mm::captureCallerFrameAnchor();
}

bool isNativeWithOneAnchor(mm::ThreadData* thread) {
    return thread->state() == ThreadState::kNative && thread->frameAnchors().size() == 1;
}

class DeltaMainAnchorTest : public ::testing::Test {
public:
    void SetUp() override {
        // Anchors are read from the chain of frame pointers.
        ASSERT_EQ(callerFrameAddress(), frameAddress()) << "The test code is built without frame pointers";
        ASSERT_TRUE(compiler::gcStackMapScheme() == compiler::GCStackMapScheme::kDeltaMain)
                << "gcStackMapScheme() was called before DeltaMainSchemeEnvironment::SetUp";
    }

    mm::ThreadData& thread() { return *memoryInit_.memoryState()->GetThreadData(); }
    MemoryState* memoryState() { return memoryInit_.memoryState(); }

private:
    ScopedMemoryInit memoryInit_;
};

} // namespace

TEST_F(DeltaMainAnchorTest, CapturedAnchorIsTheCallerFrameAndTheReturnAddress) {
    uint64_t* thisTestFrame = frameAddress();
    uint64_t* returnAddress = nullptr;

    auto anchor = captureAnchor(returnAddress);

    EXPECT_EQ(anchor.fp, thisTestFrame);
    EXPECT_EQ(anchor.pc, returnAddress);
}

TEST_F(DeltaMainAnchorTest, SwitchToNativePushesAnchorOfTheCallerAndSwitchToRunnablePopsIt) {
    uint64_t* thisTestFrame = frameAddress();

    Kotlin_mm_switchThreadStateNative_delta_main();

    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(thisTestFrame)));
    EXPECT_EQ(thread().state(), ThreadState::kNative);

    Kotlin_mm_switchThreadStateRunnable_delta_main();

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}

// Kotlin -> native -> Kotlin callback -> native again. The walker relies on the order of anchors: oldest first.
TEST_F(DeltaMainAnchorTest, NestedSwitchesKeepAnchorsOldestFirst) {
    uint64_t* outerFrame = frameAddress();

    Kotlin_mm_switchThreadStateNative_delta_main();
    // The native code calls back into Kotlin. It switches to Runnable without popping, like CalledFromNativeGuard.
    SwitchThreadState(&thread(), ThreadState::kRunnable);

    switchToNativeAndBackInNewFrame(thread(), outerFrame);

    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(outerFrame)));

    SwitchThreadState(&thread(), ThreadState::kNative);
    Kotlin_mm_switchThreadStateRunnable_delta_main();

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
}

// ThreadStateGuard pushes the anchor of the function it lives in through this pair of static functions.
TEST_F(DeltaMainAnchorTest, ThreadStateGuardStaticPairPushesAnchorOfTheCallerAndPopsIt) {
    uint64_t* thisTestFrame = frameAddress();

    EXPECT_TRUE(ThreadStateGuard::pushThreadAnchor(memoryState()));
    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(thisTestFrame)));

    ThreadStateGuard::popThreadAnchor(memoryState());
    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
}

TEST_F(DeltaMainAnchorTest, GuardToNativePushesAnchorOfTheFunctionItLivesIn) {
    uint64_t* thisTestFrame = frameAddress();

    {
        ThreadStateGuard guard(ThreadState::kNative);

        EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(thisTestFrame)));
        EXPECT_EQ(thread().state(), ThreadState::kNative);
    }

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}

// An anchor stands for the Kotlin frame that the thread leaves. A thread that is already native has none.
TEST_F(DeltaMainAnchorTest, GuardToNativeFromNativePushesNothing) {
    SwitchThreadState(&thread(), ThreadState::kNative);

    {
        ThreadStateGuard guard(ThreadState::kNative, /* reentrant = */ true);

        EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    }
}

TEST_F(DeltaMainAnchorTest, GuardToRunnableFromNativePushesNothing) {
    SwitchThreadState(&thread(), ThreadState::kNative);

    {
        ThreadStateGuard guard(ThreadState::kRunnable);

        EXPECT_THAT(thread().frameAnchors(), IsEmpty());
        EXPECT_EQ(thread().state(), ThreadState::kRunnable);
    }

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    EXPECT_EQ(thread().state(), ThreadState::kNative);
}

TEST_F(DeltaMainAnchorTest, NestedGuardsPushOnlyOneAnchor) {
    {
        ThreadStateGuard outer(ThreadState::kNative);
        {
            ThreadStateGuard inner(ThreadState::kNative, /* reentrant = */ true);

            EXPECT_THAT(thread().frameAnchors(), SizeIs(1));
        }

        EXPECT_THAT(thread().frameAnchors(), SizeIs(1));
    }

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
}

// A default guard and a moved-from guard own nothing. The anchor of another frame stays in place.
TEST_F(DeltaMainAnchorTest, DefaultGuardDoesNotTouchAnchors) {
    thread().pushStackMapAnchor(otherAnchor());

    {
        ThreadStateGuard idle;
    }

    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(gOtherFrame)));
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}

TEST_F(DeltaMainAnchorTest, MovedGuardPopsItsAnchorOnce) {
    thread().pushStackMapAnchor(otherAnchor());

    {
        ThreadStateGuard first(ThreadState::kNative);

        EXPECT_THAT(thread().frameAnchors(), SizeIs(2));
        {
            ThreadStateGuard second(std::move(first));
        }

        EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(gOtherFrame)));
        EXPECT_EQ(thread().state(), ThreadState::kRunnable);
    }

    // `first` is moved-from and was destroyed: it must not pop again.
    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(gOtherFrame)));
}

TEST_F(DeltaMainAnchorTest, MoveAssignedGuardPopsItsAnchorOnce) {
    thread().pushStackMapAnchor(otherAnchor());

    {
        ThreadStateGuard target;
        {
            ThreadStateGuard source(ThreadState::kNative);
            target = std::move(source);
        }

        EXPECT_THAT(thread().frameAnchors(), SizeIs(2));
        EXPECT_EQ(thread().state(), ThreadState::kNative);
    }

    EXPECT_THAT(thread().frameAnchors(), ElementsAre(anchorOfFrame(gOtherFrame)));
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}

// The mutator pause goes Runnable -> Native -> Runnable inside the runtime.
// The anchor is not compared with a frame: pauseMutationInScope may or may not be inlined.
TEST_F(DeltaMainAnchorTest, MutatorPausePushesAnAnchorAndResumePopsIt) {
    auto pause = thread().suspensionData().pauseMutationInScope("test");

    EXPECT_THAT(thread().frameAnchors(), ElementsAre(Field(&mm::KotlinFrameAnchor::pc, NotNull())));
    EXPECT_EQ(thread().state(), ThreadState::kNative);

    pause.resume();

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}

// Worker::waitInNativeState goes native through CallWithThreadState.
TEST_F(DeltaMainAnchorTest, CallWithThreadStateNativePushesAnAnchorForTheCall) {
    EXPECT_TRUE(CallWithThreadState<ThreadState::kNative>(isNativeWithOneAnchor, &thread()));

    EXPECT_THAT(thread().frameAnchors(), IsEmpty());
    EXPECT_EQ(thread().state(), ThreadState::kRunnable);
}
