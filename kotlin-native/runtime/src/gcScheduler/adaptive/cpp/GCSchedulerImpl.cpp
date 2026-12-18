/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "GCSchedulerImpl.hpp"

#include "mm/GlobalData.hpp"
#include "Memory.h"
#include "Logging.hpp"
#include "Porting.h"

using namespace kotlin;

gcScheduler::GCScheduler::ThreadData::Impl::Impl(GCScheduler& scheduler, mm::ThreadData& thread) noexcept :
#ifdef KONAN_RUST_RUNTIME
    scheduler_(scheduler.impl().impl().state()), thread_(thread) {}
#else
    scheduler_(scheduler.impl().impl()), mutatorAssists_(scheduler_.mutatorAssists(), thread) {}
#endif

gcScheduler::GCScheduler::ThreadData::ThreadData(gcScheduler::GCScheduler& scheduler, mm::ThreadData& thread) noexcept :
#ifdef KONAN_RUST_RUNTIME
    // Both ordinary and instrumented polls borrow the state word directly.
    // Only a standalone scheduler needs its own scheduler/thread binding.
    impl_(&scheduler == &mm::GlobalData::Instance().gcScheduler() ? nullptr : std::make_unique<Impl>(scheduler, thread)) {}
#else
    impl_(std::make_unique<Impl>(scheduler, thread)) {}
#endif

gcScheduler::GCScheduler::ThreadData::~ThreadData() = default;

gcScheduler::GCScheduler::Impl::Impl(gcScheduler::GCSchedulerConfig& config) noexcept :
#ifdef KONAN_RUST_RUNTIME
    impl_(config) {}
#else
    impl_(config, []() noexcept {
        return mm::GlobalData::Instance().gc().Schedule();
    }) {}
#endif

gcScheduler::GCScheduler::GCScheduler() noexcept : impl_(std::make_unique<Impl>(config_)) {
#ifdef KONAN_RUST_RUNTIME
    // Heap and collector borrow the process-lifetime scheduler only.
    if (this == &mm::GlobalData::Instance().gcScheduler()) impl().impl().install();
#endif
}

gcScheduler::GCScheduler::~GCScheduler() = default;

PERFORMANCE_INLINE void gcScheduler::GCScheduler::ThreadData::safePoint() noexcept {
#ifdef KONAN_RUST_RUNTIME
    if (impl_) impl().safePoint();
#else
    impl().mutatorAssists().safePoint();
#endif
}

void gcScheduler::GCScheduler::schedule() noexcept {
    impl().impl().scheduleManually();
}

void gcScheduler::GCScheduler::scheduleAndWaitFinished() noexcept {
    auto epoch = impl().impl().scheduleManually();
    NativeOrUnregisteredThreadGuard guard(/* reentrant = */ true);
    mm::GlobalData::Instance().gc().WaitFinished(epoch);
}

void gcScheduler::GCScheduler::scheduleAndWaitFinalized() noexcept {
    auto epoch = impl().impl().scheduleManually();
    NativeOrUnregisteredThreadGuard guard(/* reentrant = */ true);
    mm::GlobalData::Instance().gc().WaitFinalizers(epoch);
}

PERFORMANCE_INLINE void gcScheduler::GCScheduler::setAllocatedBytes(size_t bytes) noexcept {
    impl().impl().setAllocatedBytes(bytes);
}

PERFORMANCE_INLINE void gcScheduler::GCScheduler::onGCStart() noexcept {
    impl().impl().onGCStart();
}

PERFORMANCE_INLINE void gcScheduler::GCScheduler::onGCFinish(int64_t epoch, size_t aliveBytes) noexcept {
    impl().impl().onGCFinish(epoch, aliveBytes);
}
