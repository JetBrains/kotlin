/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include <stdexcept>
#include <thread>
#include <vector>

#include "gmock/gmock.h"
#include "gtest/gtest.h"

#include "Exceptions.h"
#include "Memory.h"
#include "Runtime.h"
#include "RuntimePrivate.hpp"
#include "TestSupport.hpp"
#include "mm/ThreadData.hpp"
#include "Types.h"

using namespace kotlin;

namespace {

class ExceptionObjHolderTest : public ::testing::Test {
public:
    static std::vector<ObjHeader*> Collect(mm::ThreadData& threadData) {
        threadData.externalRCRefRegistry().publish();
        std::vector<ObjHeader*> result;
        for (const auto& obj : mm::ExternalRCRefRegistry::instance().roots()) {
            result.push_back(obj);
        }
        return result;
    }

private:
};

} // namespace

TEST_F(ExceptionObjHolderTest, NothingByDefault) {
    RunInNewThread([](mm::ThreadData& threadData) { EXPECT_THAT(Collect(threadData), testing::IsEmpty()); });
}

TEST_F(ExceptionObjHolderTest, Throw) {
    RunInNewThread([](mm::ThreadData& threadData) {
        ASSERT_THAT(Collect(threadData), testing::IsEmpty());

        ObjHeader exception{};
        try {
            ExceptionObjHolder::Throw(&exception);
        } catch (...) {
            EXPECT_THAT(Collect(threadData), testing::ElementsAre(&exception));
        }
        EXPECT_THAT(Collect(threadData), testing::IsEmpty());
    });
}

TEST_F(ExceptionObjHolderTest, LastOwnerOnUnregisteredThread) {
    ObjHeader exception{};
    std::exception_ptr stored;
    // ScopedMemoryInit clears all pending roots, including live ones.
    // Use normal detach so the exception's root survives its producer.
    ScopedThread([&] {
        auto* state = InitMemoryForTests();
        SwitchThreadState(state, ThreadState::kRunnable);
        try {
            ExceptionObjHolder::Throw(&exception);
        } catch (...) {
            stored = std::current_exception();
        }
        SwitchThreadState(state, ThreadState::kNative);
        DeinitMemoryForTests(state);
    });
    ASSERT_TRUE(stored);
    RunInNewThread([&](mm::ThreadData& threadData) {
        EXPECT_THAT(Collect(threadData), testing::ElementsAre(&exception));
        try {
            std::rethrow_exception(stored);
        } catch (ExceptionObjHolder& e) {
            EXPECT_EQ(e.GetExceptionObject(), &exception);
        }
        std::thread([owner = std::move(stored)]() mutable { owner = nullptr; }).join();
        EXPECT_THAT(Collect(threadData), testing::IsEmpty());
    });
}

TEST_F(ExceptionObjHolderTest, ThrowInsideCatch) {
    RunInNewThread([](mm::ThreadData& threadData) {
        ASSERT_THAT(Collect(threadData), testing::IsEmpty());

        ObjHeader exception1{};
        try {
            ExceptionObjHolder::Throw(&exception1);
        } catch (...) {
            ObjHeader exception2{};
            try {
                ExceptionObjHolder::Throw(&exception2);
            } catch (...) {
                EXPECT_THAT(Collect(threadData), testing::UnorderedElementsAre(&exception1, &exception2));
            }
            EXPECT_THAT(Collect(threadData), testing::ElementsAre(&exception1));
        }
        EXPECT_THAT(Collect(threadData), testing::IsEmpty());
    });
}

TEST_F(ExceptionObjHolderTest, StoreException) {
    RunInNewThread([](mm::ThreadData& threadData) {
        ASSERT_THAT(Collect(threadData), testing::IsEmpty());

        ObjHeader exception1{};
        std::exception_ptr storedException1;
        try {
            ExceptionObjHolder::Throw(&exception1);
        } catch (...) {
            storedException1 = std::current_exception();
        }
        EXPECT_THAT(Collect(threadData), testing::ElementsAre(&exception1));

        ObjHeader exception2{};
        std::exception_ptr storedException2;
        try {
            ExceptionObjHolder::Throw(&exception2);
        } catch (...) {
            storedException2 = std::current_exception();
        }
        EXPECT_THAT(Collect(threadData), testing::UnorderedElementsAre(&exception1, &exception2));

        storedException1 = std::exception_ptr();
        EXPECT_THAT(Collect(threadData), testing::ElementsAre(&exception2));

        storedException2 = std::exception_ptr();
        EXPECT_THAT(Collect(threadData), testing::IsEmpty());
    });
}

TEST_F(ExceptionObjHolderTest, InitializerRestoresFrameAndEndsCatchDuringTranslation) {
    RunInNewThread([](mm::ThreadData& thread) {
        ObjHolder outer;
        auto* saved = getCurrentFrame();
        static ObjHeader failure{};
        auto init = [] {
            // Generated code can unwind past a frame without a LeaveFrame.
            FrameOverlay frame{};
            EnterFrame(reinterpret_cast<ObjHeader**>(&frame), 0, sizeof(frame) / sizeof(void*));
            ExceptionObjHolder::Throw(&failure);
        };

        // StaticInitializationFailure throws std::runtime_error in test support.
        // Its unwind must end the original catch and release the stable root.
        uintptr_t global = internal::FILE_NOT_INITIALIZED;
        EXPECT_THROW(CallInitGlobalPossiblyLock(&global, init, nullptr), std::runtime_error);
        EXPECT_EQ(global, internal::FILE_FAILED_TO_INITIALIZE);
        EXPECT_EQ(getCurrentFrame(), saved);
        EXPECT_FALSE(std::current_exception());
        EXPECT_THAT(Collect(thread), testing::IsEmpty());

        uintptr_t local = internal::FILE_NOT_INITIALIZED;
        EXPECT_THROW(CallInitThreadLocal(nullptr, &local, init, nullptr), std::runtime_error);
        EXPECT_EQ(local, internal::FILE_FAILED_TO_INITIALIZE);
        EXPECT_EQ(getCurrentFrame(), saved);
        EXPECT_FALSE(std::current_exception());
        EXPECT_THAT(Collect(thread), testing::IsEmpty());
    });
}

TEST_F(ExceptionObjHolderTest, ForeignExceptionLeavesKotlinCodeUnchanged) {
    std::exception_ptr original;
    auto rethrow = [&] {
        try {
            throw std::logic_error("foreign callback");
        } catch (...) {
            original = std::current_exception();
            HandleCurrentExceptionWhenLeavingKotlinCode();
        }
    };
    try {
        rethrow();
        FAIL() << "Expected foreign exception";
    } catch (const std::logic_error&) {
        EXPECT_EQ(original, std::current_exception());
    }
    EXPECT_FALSE(std::current_exception());
}

TEST_F(ExceptionObjHolderTest, ForeignInitializerFailureBypassesKotlinCatch) {
    RunInNewThread([](mm::ThreadData& thread) {
        ObjHolder outer;
        auto* saved = getCurrentFrame();
        auto init = [] {
            FrameOverlay frame{};
            EnterFrame(reinterpret_cast<ObjHeader**>(&frame), 0, sizeof(frame) / sizeof(void*));
            throw std::logic_error("foreign initializer");
        };
        uintptr_t local = internal::FILE_NOT_INITIALIZED;
        EXPECT_THROW(CallInitThreadLocal(nullptr, &local, init, nullptr), std::logic_error);
        EXPECT_EQ(getCurrentFrame(), saved);
        EXPECT_FALSE(std::current_exception());
        EXPECT_THAT(Collect(thread), testing::IsEmpty());
    });
}
