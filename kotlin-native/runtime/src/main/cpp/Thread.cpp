/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <thread>

#include "ExternalRCRef.hpp"
#include "Memory.h"
#include "Runtime.h"
#include "Types.h"
#include "porting/ThreadExit.hpp"
#include "porting/Threading.hpp"

using namespace kotlin;

extern "C" void Kotlin_internal_executeAndRelease(mm::RawExternalRCRef* action);

extern "C" void Kotlin_native_concurrent_startThreadImpl(mm::RawExternalRCRef* routine) {
    ThreadStateGuard guard(ThreadState::kNative);
    std::thread thread([routine] {
        {
            CalledFromNativeGuard guard;
            Kotlin_internal_executeAndRelease(routine);
        }
        porting::OnRuntimeThreadFinishing();
    });
    thread.detach();
}

extern "C" KULong Kotlin_native_concurrent_currentThreadId() {
    return porting::CurrentThreadHandle();
}
