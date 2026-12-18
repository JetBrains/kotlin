/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <atomic>
#include <cstddef>

#include "gcScheduler/GCSchedulerConfig.hpp"
#include "mm/AppStateTracking.hpp"
#include "mm/GlobalData.hpp"

namespace kotlin::gcScheduler::internal {

static_assert(sizeof(std::atomic<mm::AppStateTracking::State>) == 4);
static_assert(static_cast<int>(mm::AppStateTracking::State::kBackground) == 1);

struct RustPacerState;
enum class RustPolicy : uint32_t { kAdaptive = 0, kManual = 1, kAggressive = 2 };
extern "C" RustPacerState* Kotlin_Rust_schedulerCreate(
        RustPolicy, GCSchedulerConfig*, const std::atomic<mm::AppStateTracking::State>*, void* testContext,
        int64_t (*testClock)() noexcept, int64_t (*testSchedule)(void*) noexcept) noexcept;
extern "C" void Kotlin_Rust_schedulerDestroy(RustPacerState*) noexcept;
extern "C" void Kotlin_Rust_schedulerInstall(RustPacerState*) noexcept;
extern "C" void Kotlin_Rust_schedulerStart(const RustPacerState*) noexcept;
extern "C" void Kotlin_Rust_schedulerFinish(const RustPacerState*, int64_t epoch, size_t live) noexcept;
extern "C" int64_t Kotlin_Rust_scheduleManually(const RustPacerState*) noexcept;
extern "C" void Kotlin_Rust_allocatedBytes(const RustPacerState*, size_t bytes) noexcept;

class RustPacer : private Pinned {
public:
    explicit RustPacer(
            GCSchedulerConfig& config, RustPolicy policy, void* context = nullptr, int64_t (*clock)() noexcept = nullptr,
            int64_t (*schedule)(void*) noexcept = nullptr) noexcept :
        state_(Kotlin_Rust_schedulerCreate(
                policy, &config, mm::GlobalData::Instance().appStateTracking().stateAddress(), context, clock, schedule)) {}

    ~RustPacer() { Kotlin_Rust_schedulerDestroy(state_); }

    void install() noexcept { Kotlin_Rust_schedulerInstall(state_); }
    void onGCStart() noexcept { Kotlin_Rust_schedulerStart(state_); }
    void onGCFinish(int64_t epoch, size_t bytes) noexcept { Kotlin_Rust_schedulerFinish(state_, epoch, bytes); }
    void setAllocatedBytes(size_t bytes) noexcept { Kotlin_Rust_allocatedBytes(state_, bytes); }
    int64_t scheduleManually() noexcept { return Kotlin_Rust_scheduleManually(state_); }

    RustPacerState* state() const noexcept { return state_; }

private:
    RustPacerState* const state_;
};

} // namespace kotlin::gcScheduler::internal
