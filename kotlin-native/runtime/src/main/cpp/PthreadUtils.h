/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#ifndef RUNTIME_PTHREAD_UTILS_H
#define RUNTIME_PTHREAD_UTILS_H

#include <cstdint>
#if KONAN_MSVC
#include <windows.h>

using WorkerMutex = SRWLOCK;
using WorkerCondition = CONDITION_VARIABLE;
#else
#include <pthread.h>

using WorkerMutex = pthread_mutex_t;
using WorkerCondition = pthread_cond_t;
#endif

// Releases mutex and waits on cond for timeoutNanoseconds.
// Returns ETIMEDOUT if timeoutNanoseconds has passed.
int WaitOnCondVar(
    WorkerCondition* cond,
    WorkerMutex* mutex,
    uint64_t timeoutNanoseconds,
    uint64_t* microsecondsPassed = nullptr);

#endif  // RUNTIME_PTHREAD_UTILS_H
