/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <pthread.h>
#include <time.h>

#include "CrashHandler.hpp"
#include "Runtime.h"
#include "RuntimePrivate.hpp"
#include "Worker.h"

using namespace kotlin;

// Platform ABI used by rust/platform.rs.
static_assert(CLOCK_REALTIME == 0);
#if KONAN_APPLE
static_assert(CLOCK_MONOTONIC_RAW == 4 && sizeof(pthread_key_t) == 8);
#else
static_assert(CLOCK_MONOTONIC == 1 && sizeof(pthread_key_t) == 4);
#endif

extern "C" bool Kotlin_Rust_initGlobalRuntime() noexcept;

bool kotlin::initializeGlobalRuntimeIfNeeded() noexcept {
    return Kotlin_Rust_initGlobalRuntime();
}

extern "C" void Kotlin_Rust_initSharedRuntime() noexcept {
    crashHandlerInit();
    initGlobalMemory();
}

extern "C" Worker* Kotlin_Rust_workerInit(MemoryState* memory) noexcept {
    return WorkerInit(memory);
}

extern "C" KInt Kotlin_Rust_workerDeinit(Worker* worker) noexcept {
    auto id = GetWorkerId(worker);
    WorkerDeinit(worker);
    return id;
}

extern "C" void Kotlin_Rust_workerCleanup(KInt id) noexcept {
    WorkerDestroyThreadDataIfNeeded(id);
}

static_assert(internal::FILE_NOT_INITIALIZED == 0 && internal::FILE_BEING_INITIALIZED == 1 &&
              internal::FILE_INITIALIZED == 2 && internal::FILE_FAILED_TO_INITIALIZE == 3);
