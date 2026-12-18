/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadData.hpp"
#include "mm/ThreadSuspension.hpp"

#include <condition_variable>

#include "CallsChecker.hpp"
#include "Logging.hpp"
#include "Porting.h"
#include "mm/SafePoint.hpp"
#ifdef KONAN_RUST_RUNTIME
#include "mm/ThreadState.hpp"
#endif

using namespace kotlin;

namespace {

#ifdef KONAN_RUST_RUNTIME
thread_local bool ownsSuspension = false;
#else
[[clang::no_destroy]] thread_local std::optional<mm::SafePointActivator> gSafePointActivator = std::nullopt;
#endif
[[clang::no_destroy]] std::mutex gSuspensionRequestMutex;
[[clang::no_destroy]] std::condition_variable gSuspensionCondVar;

} // namespace

#ifdef KONAN_RUST_RUNTIME
extern "C" bool Kotlin_Rust_trySuspendThreads(mm::internal::SuspensionReason reason) noexcept;
extern "C" void Kotlin_Rust_resumeThreads() noexcept;
extern "C" void Kotlin_Rust_waitUntilResumed() noexcept;
extern "C" void Kotlin_Rust_waitForMutator(const std::atomic<ThreadState>* state) noexcept;
extern "C" void Kotlin_Rust_resumeMutator(std::atomic<ThreadState>* state) noexcept;

void mm::ThreadSuspensionData::waitUntilSuspendedOrNative() noexcept {
    Kotlin_Rust_waitForMutator(&state_);
}

extern "C" void Kotlin_Rust_parkForSuspension() noexcept {
    std::unique_lock lock(gSuspensionRequestMutex);
    gSuspensionCondVar.wait(lock, [] { return !mm::IsThreadSuspensionRequested(); });
}

extern "C" void Kotlin_Rust_wakeSuspended() noexcept {
    // Serialize the notification with the predicate check in the waiter.
    // The Rust side has already cleared the request before calling us.
    std::unique_lock lock(gSuspensionRequestMutex);
    lock.unlock();
    gSuspensionCondVar.notify_all();
}
#else
std::atomic<mm::internal::SuspensionReason> mm::internal::gSuspensionRequestReason = nullptr;
#endif

PERFORMANCE_INLINE mm::ThreadSuspensionData::MutatorPauseHandle::MutatorPauseHandle(const char* reason, mm::ThreadData& threadData) noexcept
    :
    reason_(reason), threadData_(threadData), pauseStartTimeMicros_(konan::getTimeMicros()) {
    auto prevState = threadData_.suspensionData().setStateNoSafePoint(ThreadState::kNative);
    // no special reason, fill free to implement pause from native if needed
    RuntimeAssert(prevState == ThreadState::kRunnable, "Expected runnable state");
    RuntimeLogDebug({logging::Tag::kPause}, "Suspending mutation (%s)", reason_);
}

PERFORMANCE_INLINE mm::ThreadSuspensionData::MutatorPauseHandle::~MutatorPauseHandle() noexcept {
    if (!resumed) resume();
}

PERFORMANCE_INLINE void mm::ThreadSuspensionData::MutatorPauseHandle::resume() noexcept {
    RuntimeAssert(!resumed, "Must not be resumed yet");
#ifdef KONAN_RUST_RUNTIME
    AssertThreadState(&threadData_, ThreadState::kNative);
    Kotlin_Rust_resumeMutator(&threadData_.suspensionData().state_);
#else
    auto prevState = threadData_.suspensionData().setStateNoSafePoint(ThreadState::kRunnable);
    RuntimeAssert(prevState == ThreadState::kNative, "Expected native state");
#endif
    auto pauseTimeMicros = konan::getTimeMicros() - pauseStartTimeMicros_;
    RuntimeLogInfo({logging::Tag::kPause}, "Resuming mutation after %" PRIu64 " microseconds of suspension (%s)", pauseTimeMicros, reason_);
    resumed = true;
}

#ifdef KONAN_RUST_RUNTIME
// The collector continues to observe this word through std::atomic<ThreadState>.
static_assert(sizeof(ThreadState) == sizeof(int32_t) && std::atomic<ThreadState>::is_always_lock_free);
static_assert(sizeof(std::atomic<ThreadState>) == 4 && alignof(std::atomic<ThreadState>) == 4);
static_assert(static_cast<int32_t>(ThreadState::kRunnable) == 0 && static_cast<int32_t>(ThreadState::kNative) == 1);
extern "C" ThreadState Kotlin_Rust_setThreadState(std::atomic<ThreadState>* state, ThreadState newState, mm::ThreadData* thread) noexcept;
#endif

kotlin::ThreadState kotlin::mm::ThreadSuspensionData::setState(kotlin::ThreadState newState) noexcept {
#ifdef KONAN_RUST_RUNTIME
    // TLS may already be gone during thread detach. Use the thread attached to this state word.
    ThreadState oldState = Kotlin_Rust_setThreadState(&state_, newState, &threadData_);
    AssertThreadState(&threadData_, newState);
#else
    ThreadState oldState = state_.exchange(newState);
    if (oldState == ThreadState::kNative && newState == ThreadState::kRunnable) {
        // Must use already acquired `ThreadData` because TLS may be in invalid state e.g. during thread detach.
        // Also, this must load SP in sequentially consistent order, because GC
        // may have touched this thread's data, and we must synchronize before
        // continuing.
        // GC would have either changed stored SP handler (with seq_cst),
        // or would have changed `internal::gSuspensionRequested` (with seq_cst),
        // so, loading SP here, or checking `internal::gSuspensionRequested` in
        // `suspendIfRequested` is enough.
        safePoint(threadData_, std::memory_order_seq_cst);
    }
#endif
    return oldState;
}

NO_EXTERNAL_CALLS_CHECK void kotlin::mm::ThreadSuspensionData::suspendIfRequested() noexcept {
#ifdef KONAN_RUST_RUNTIME
    if (auto* reason = internal::Kotlin_Rust_suspensionReason()) {
        auto pauseHandle = pauseMutationInScope(reason);
        threadData_.gc().OnSuspendForGC();
    }
#else
    if (IsThreadSuspensionRequested()) {
        auto pauseHandle = pauseMutationInScope(internal::gSuspensionRequestReason.load(std::memory_order_relaxed));

        threadData_.gc().OnSuspendForGC();
        std::unique_lock lock(gSuspensionRequestMutex);
        gSuspensionCondVar.wait(lock, []() { return !IsThreadSuspensionRequested(); });

        // Must return to running state under the lock.
        pauseHandle.resume();
    }
#endif
}

void mm::ThreadSuspensionData::requestThreadsSuspension(const char* reason) noexcept {
    RuntimeAssert(state() == ThreadState::kRunnable, "Requesting thread suspension from the Native state may lead to a deadlock");

    while (!TryRequestThreadsSuspension(reason)) {
        mm::safePoint(threadData_);
    }
}

PERFORMANCE_INLINE mm::ThreadSuspensionData::MutatorPauseHandle mm::ThreadSuspensionData::pauseMutationInScope(
        const char* reason) noexcept {
    return MutatorPauseHandle(reason, threadData_);
}

void kotlin::mm::RequestThreadsSuspension(internal::SuspensionReason reason) noexcept {
    RuntimeAssert(
            !mm::ThreadRegistry::Instance().IsCurrentThreadRegistered(),
            "Registered thread must properly handle concurrent suspension requests (suspend if requested)");

    while (!TryRequestThreadsSuspension(reason)) {
#ifdef KONAN_RUST_RUNTIME
        Kotlin_Rust_waitUntilResumed();
#else
        std::unique_lock lock(gSuspensionRequestMutex);
        gSuspensionCondVar.wait(lock, []() { return !IsThreadSuspensionRequested(); });
#endif
    }
}

bool kotlin::mm::TryRequestThreadsSuspension(internal::SuspensionReason reason) noexcept {
    CallsCheckerIgnoreGuard guard;

#ifdef KONAN_RUST_RUNTIME
    RuntimeAssert(!ownsSuspension, "Current thread already suspended threads.");
    if (!Kotlin_Rust_trySuspendThreads(reason)) return false;
    ownsSuspension = true;
#else
    RuntimeAssert(gSafePointActivator == std::nullopt, "Current thread already suspended threads.");
    {
        std::unique_lock lock(gSuspensionRequestMutex);
        // Someone else has already suspended threads.
        if (internal::gSuspensionRequestReason.load(std::memory_order_relaxed) != nullptr) {
            return false;
        }
        // First enable safepoints.
        gSafePointActivator = mm::SafePointActivator();
        // At this point, the mutators are starting to enter safepoint slow paths, but they are not getting
        // suspended there and continue executing user code.
        // Now request the threads suspension.
        internal::gSuspensionRequestReason.store(reason);
        // The mutators will now start to suspend on their next encountered safepoints.
    }
#endif

    return true;
}

void kotlin::mm::WaitForThreadsSuspension() noexcept {
    auto& threadRegistry = kotlin::mm::ThreadRegistry::Instance();
    auto* currentThread = (threadRegistry.IsCurrentThreadRegistered()) ? threadRegistry.CurrentThreadData() : nullptr;
#ifdef KONAN_RUST_RUNTIME
    for (auto& thread : threadRegistry.LockForIter()) {
        if (&thread != currentThread) thread.suspensionData().waitUntilSuspendedOrNative();
    }
#else
    // Spin waiting for threads to suspend. Ignore Native threads.
    threadRegistry.waitAllThreads([currentThread](mm::ThreadData& thread) noexcept {
        return &thread == currentThread || thread.suspensionData().suspendedOrNative();
    });
#endif
}

void kotlin::mm::ResumeThreads() noexcept {
#ifdef KONAN_RUST_RUNTIME
    RuntimeAssert(ownsSuspension, "Current thread must have suspended threads");
    ownsSuspension = false;
    Kotlin_Rust_resumeThreads();
#else
    RuntimeAssert(gSafePointActivator != std::nullopt, "Current thread must have suspended threads");
    gSafePointActivator = std::nullopt;

    // From the std::condition_variable docs:
    // Even if the shared variable is atomic, it must be modified under
    // the mutex in order to correctly publish the modification to the waiting thread.
    // https://en.cppreference.com/w/cpp/thread/condition_variable
    {
        std::unique_lock lock(gSuspensionRequestMutex);
        internal::gSuspensionRequestReason.store(nullptr);
    }
    gSuspensionCondVar.notify_all();
#endif
}
