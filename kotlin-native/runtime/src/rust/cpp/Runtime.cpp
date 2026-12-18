/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <sched.h>

#include "CallsChecker.hpp"
#include "CrashHandler.hpp"
#include "Exceptions.h"
#include "Logging.hpp"
#include "ObjCExportInit.h"
#include "Runtime.h"
#include "RuntimePrivate.hpp"
#include "Worker.h"

using namespace kotlin;

namespace {
// Stable Rust cannot declare a native TLS key. Store only an opaque pointer
// here. The state itself survives until the thread-exit callback.
THREAD_LOCAL_VARIABLE void* currentRuntime = nullptr;
}

extern "C" ALWAYS_INLINE void** Kotlin_Rust_runtimeSlot() noexcept {
    return &currentRuntime;
}

extern "C" void Kotlin_Rust_onThreadExit(void (*callback)(void*), void* arg) noexcept {
    konan::onThreadExit(callback, arg);
}

extern "C" bool Kotlin_Rust_initGlobalRuntime() noexcept;

bool kotlin::initializeGlobalRuntimeIfNeeded() noexcept {
    return Kotlin_Rust_initGlobalRuntime();
}

extern "C" void Kotlin_Rust_initPlatform() noexcept {
    konan::consoleInit();
    logging::OnRuntimeInit();
    crashHandlerInit();
    initGlobalMemory();
#if KONAN_OBJC_INTEROP
    Kotlin_ObjCExport_initialize();
#endif
}

extern "C" void Kotlin_Rust_setRunnable(MemoryState* memory, bool runnable, bool reentrant) noexcept {
    SwitchThreadState(memory, runnable ? ThreadState::kRunnable : ThreadState::kNative, reentrant);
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

extern "C" uintptr_t Kotlin_Rust_threadId() noexcept {
    return konan::currentThreadId();
}

// Like RWSpinLock::yield, a contended scheduling request can give up its
// time slice while runnable. The ticket holder never waits for collection.
extern "C" NO_EXTERNAL_CALLS_CHECK NO_INLINE void Kotlin_Rust_yieldWhileScheduling() noexcept {
    sched_yield();
}

static_assert(internal::FILE_NOT_INITIALIZED == 0 && internal::FILE_BEING_INITIALIZED == 1 &&
              internal::FILE_INITIALIZED == 2 && internal::FILE_FAILED_TO_INITIALIZE == 3);

// ExceptionObjHolder must be caught with the C++ personality. Restore the
// shadow stack before publishing failure, including when init unwinds.
extern "C" void Kotlin_Rust_invokeInitializer(void (*init)(), uintptr_t* state, const TypeInfo* typeInfo) {
    try {
        CurrentFrameGuard guard;
        init();
    } catch (ExceptionObjHolder& e) {
        ObjHolder holder;
        auto* exception = Kotlin_getExceptionObject(&e, holder.slot());
        std_support::atomic_ref{*state}.store(internal::FILE_FAILED_TO_INITIALIZE, std::memory_order_release);
        StaticInitializationFailure(exception, typeInfo);
    }
}
