/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/Threading.hpp"

#include <pthread.h>

#include "Runtime.h"

uint64_t kotlin::porting::CurrentThreadHandle() noexcept {
    return pthread_self();
}

uint64_t kotlin::porting::ThreadHandleOf(std::thread& thread) noexcept {
    // An OS lock can make the caller wait for a thread that enters or leaves Kotlin.
    // It deadlocks if the runtime holds the lock of the worker registry here.
    std::thread([] { Kotlin_initRuntimeIfNeeded(); }).join();
    return thread.native_handle();
}

int kotlin::porting::SetThreadName(const char*) noexcept {
    return 0;
}
