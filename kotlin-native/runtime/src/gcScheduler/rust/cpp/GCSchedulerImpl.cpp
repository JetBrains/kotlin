/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "RustPacer.hpp"

#include "gcScheduler/GCScheduler.hpp"
#include "Memory.h"

using namespace kotlin;

namespace {

using gcScheduler::internal::RustPolicy;

#if defined(KONAN_RUST_SCHEDULER_ADAPTIVE)
constexpr auto kPolicy = RustPolicy::kAdaptive;
#elif defined(KONAN_RUST_SCHEDULER_MANUAL)
constexpr auto kPolicy = RustPolicy::kManual;
#elif defined(KONAN_RUST_SCHEDULER_AGGRESSIVE)
constexpr auto kPolicy = RustPolicy::kAggressive;
#else
#error Missing Rust scheduler policy
#endif

} // namespace

// Keep the public scheduler ABI for shared runtime callers. The actual
// allocation, poll and collector paths communicate directly within Rust.
class gcScheduler::GCScheduler::Impl : public gcScheduler::internal::RustPacer {
public:
    explicit Impl(gcScheduler::GCSchedulerConfig& config) noexcept : RustPacer(config, kPolicy) {}
};

gcScheduler::GCScheduler::GCScheduler() noexcept : impl_(std::make_unique<Impl>(config_)) {
    if (this == &mm::GlobalData::Instance().gcScheduler()) impl().install();
}

gcScheduler::GCScheduler::~GCScheduler() = default;

void gcScheduler::GCScheduler::schedule() noexcept {
    impl().scheduleManually();
}

void gcScheduler::GCScheduler::scheduleAndWaitFinished() noexcept {
    auto epoch = impl().scheduleManually();
    NativeOrUnregisteredThreadGuard guard(/* reentrant = */ true);
    mm::GlobalData::Instance().gc().WaitFinished(epoch);
}

void gcScheduler::GCScheduler::scheduleAndWaitFinalized() noexcept {
    auto epoch = impl().scheduleManually();
    NativeOrUnregisteredThreadGuard guard(/* reentrant = */ true);
    mm::GlobalData::Instance().gc().WaitFinalizers(epoch);
}

void gcScheduler::GCScheduler::setAllocatedBytes(size_t bytes) noexcept {
    impl().setAllocatedBytes(bytes);
}

void gcScheduler::GCScheduler::onGCStart() noexcept {
    impl().onGCStart();
}

void gcScheduler::GCScheduler::onGCFinish(int64_t epoch, size_t aliveBytes) noexcept {
    impl().onGCFinish(epoch, aliveBytes);
}
