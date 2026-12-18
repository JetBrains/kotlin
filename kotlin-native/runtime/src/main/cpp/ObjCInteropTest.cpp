/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#if defined(KONAN_OBJC_INTEROP) && defined(KONAN_RUST_RUNTIME)

#include <objc/objc-exception.h>
#include <objc/runtime.h>

#include "gtest/gtest.h"
#include "TestSupport.hpp"

using namespace kotlin;

extern "C" id Kotlin_objc_retain_inNative(id object);

namespace {

id throwingRetain(id, SEL) {
    EXPECT_EQ(GetThreadState(), ThreadState::kNative);
    // Throw an immortal object. Throwing the receiver here would recursively
    // invoke this method as the Objective-C runtime retains the exception.
    objc_exception_throw(reinterpret_cast<id>(objc_getClass("NSObject")));
    return nullptr;
}

} // namespace

TEST(ObjCInteropTest, RetainRestoresStateOnForeignUnwind) {
    RunInNewThread([](mm::ThreadData& thread) {
        auto cls = objc_allocateClassPair(objc_getClass("NSObject"), "KotlinTestThrowingRetain", 0);
        ASSERT_NE(cls, nullptr);
        ASSERT_TRUE(class_addMethod(cls, sel_registerName("retain"), reinterpret_cast<IMP>(&throwingRetain), "@@:"));
        objc_registerClassPair(cls);
        auto object = class_createInstance(cls, 0);
        ASSERT_NE(object, nullptr);

        EXPECT_ANY_THROW(Kotlin_objc_retain_inNative(object));
        EXPECT_EQ(thread.state(), ThreadState::kRunnable);
        {
            ThreadStateGuard guard(ThreadState::kNative);
            EXPECT_ANY_THROW(Kotlin_objc_retain_inNative(object));
            EXPECT_EQ(thread.state(), ThreadState::kNative);
        }
        object_dispose(object);
        objc_disposeClassPair(cls);
    });
}

#endif
