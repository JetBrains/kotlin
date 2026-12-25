/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/ThreadId.hpp"

#if KONAN_WINDOWS
#include <windows.h>
#elif KONAN_APPLE
#include <pthread.h>
#include "KAssert.h"
#else
#include <unistd.h>
#if KONAN_LINUX
#include <sys/syscall.h>
#endif
#endif

uintptr_t kotlin::porting::CurrentThreadId() noexcept {
#if KONAN_APPLE
    uint64_t tid;
    RuntimeCheck(!pthread_threadid_np(pthread_self(), &tid), "Error getting thread id");
    if constexpr (sizeof(uintptr_t) < sizeof(tid)) {
        RuntimeCheck(tid <= UINTPTR_MAX, "Thread id does not fit in a pointer");
    }
    return static_cast<uintptr_t>(tid);
#elif KONAN_ANDROID
    return gettid();
#elif KONAN_LINUX
    // Older versions of glibc do not expose gettid().
    return static_cast<uintptr_t>(syscall(__NR_gettid));
#elif KONAN_WINDOWS
    return GetCurrentThreadId();
#else
#error "Provide CurrentThreadId for this target"
#endif
}
