/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <atomic>
#include <functional>

#include "CallsChecker.hpp"
#include "Clock.hpp"
#include "Logging.hpp"
#include "gcScheduler/EpochScheduler.hpp"
#include "gcScheduler/GCSchedulerConfig.hpp"
#include "mm/AppStateTracking.hpp"
#include "mm/GlobalData.hpp"
#include "mm/ThreadData.hpp"

namespace kotlin::gcScheduler::internal {

struct RustAssistsState;
extern "C" RustAssistsState* Kotlin_RustAssists_Create() noexcept;
extern "C" void Kotlin_RustAssists_Destroy(RustAssistsState*) noexcept;
extern "C" int64_t Kotlin_RustAssists_Requested(const RustAssistsState*) noexcept;
extern "C" int64_t Kotlin_RustAssists_Pending(const RustAssistsState*) noexcept;
extern "C" void Kotlin_RustAssists_Request(const RustAssistsState*, int64_t epoch) noexcept;
extern "C" void Kotlin_RustAssists_Wait(const RustAssistsState*, int64_t epoch) noexcept;
extern "C" void Kotlin_RustAssists_Complete(const RustAssistsState*, int64_t epoch) noexcept;

// Keep the runtime's native-state transition and timing scope. Rust owns
// the request, polling activation, waiting and release acknowledgement.
class RustAssists : private Pinned {
public:
    class ThreadData : private Pinned {
    public:
        ThreadData(RustAssists& owner, mm::ThreadData& thread) noexcept : state_(owner.state_), thread_(thread) {}

        void safePoint() noexcept {
            auto epoch = Kotlin_RustAssists_Pending(state_);
            if (epoch == 0) return;
            auto pause = thread_.suspensionData().pauseMutationInScope("assisting GC");
            RuntimeLogDebug({kTagGC}, "Thread is assisting for epoch %" PRId64, epoch);
            Kotlin_RustAssists_Wait(state_, epoch);
            RuntimeLogDebug({kTagGC}, "Thread has assisted for epoch %" PRId64, epoch);
        }

    private:
        RustAssistsState* const state_;
        mm::ThreadData& thread_;
    };

    ~RustAssists() { Kotlin_RustAssists_Destroy(state_); }

    void requestAssists(int64_t epoch) noexcept {
        CallsCheckerIgnoreGuard guard;
        Kotlin_RustAssists_Request(state_, epoch);
    }

    void completeEpoch(int64_t epoch) noexcept { Kotlin_RustAssists_Complete(state_, epoch); }

    int64_t assistsRequested(std::memory_order) const noexcept { return Kotlin_RustAssists_Requested(state_); }

private:
    RustAssistsState* const state_ = Kotlin_RustAssists_Create();
};

// Mirrors Adaptive in pacer/adaptive.rs. After initialization only Rust accesses
// the mutable words. The remaining fields borrow the pinned scheduler and config.
struct RustPacer {
    size_t target;
    size_t trigger;
    size_t state;
    int64_t pending;
    int64_t startedUs;
    int64_t deadlineUs;
    void* context;
    const std::atomic<int64_t>* intervalUs;
    int64_t (*nowUs)() noexcept;
    bool (*inBackground)() noexcept;
    bool (*assistsEnabled)(void*) noexcept;
    int64_t (*schedule)(void*, size_t) noexcept;
    void (*assist)(void*, int64_t) noexcept;
};

static_assert(sizeof(RustPacer) == 104 && offsetof(RustPacer, context) == 48 && alignof(RustPacer) == 8);
static_assert(sizeof(std::atomic<int64_t>) == 8 && alignof(std::atomic<int64_t>) == 8);

extern "C" void Kotlin_Rust_installTimer(RustPacer*) noexcept;
extern "C" uint64_t Kotlin_Rust_timerDelay(const RustPacer*) noexcept;
extern "C" void Kotlin_Rust_schedulerStart(const RustPacer*) noexcept;
extern "C" int64_t Kotlin_Rust_scheduleManually(const RustPacer*) noexcept;
extern "C" void Kotlin_Rust_allocatedBytes(const RustPacer*, size_t bytes) noexcept;
extern "C" size_t Kotlin_Rust_schedulerFinish(
        const RustPacer*, int64_t epoch, size_t live, size_t target, double utilization, size_t min, size_t max, double coefficient) noexcept;

template <typename Clock>
class GCSchedulerDataAdaptive : private Pinned {
public:
    GCSchedulerDataAdaptive(GCSchedulerConfig& config, std::function<int64_t()> scheduleGC) noexcept :
        config_(config),
        scheduleGC_(std::move(scheduleGC)),
        pacer_{0, 0, 0, 0, 0, 0, this, &config.regularGcIntervalMicroseconds, nowUs, inBackground, assistsEnabled, schedule, assist} {
        reset(0, 0, false);
        onGCStart();
        RuntimeLogInfo({kTagGC}, "Adaptive GC scheduler initialized");
    }

    void installTimer() noexcept { Kotlin_Rust_installTimer(&pacer_); }
    uint64_t timerDelay() noexcept { return Kotlin_Rust_timerDelay(&pacer_); }
    void onGCStart() noexcept { Kotlin_Rust_schedulerStart(&pacer_); }
    void setAllocatedBytes(size_t bytes) noexcept { Kotlin_Rust_allocatedBytes(&pacer_, bytes); }
    int64_t scheduleManually() noexcept { return Kotlin_Rust_scheduleManually(&pacer_); }
    RustAssists& mutatorAssists() noexcept { return mutatorAssists_; }

    void onGCFinish(int64_t epoch, size_t bytes) noexcept {
        reset(epoch, bytes, config_.autoTune.load());
        mutatorAssists_.completeEpoch(epoch);
    }

private:
    static int64_t nowUs() noexcept {
        return std::chrono::duration_cast<microseconds>(Clock::now().time_since_epoch()).count().value;
    }

    static bool inBackground() noexcept {
        return mm::GlobalData::Instance().appStateTracking().state() == mm::AppStateTracking::State::kBackground;
    }

    static bool assistsEnabled(void* context) noexcept {
        return static_cast<GCSchedulerDataAdaptive*>(context)->config_.mutatorAssists();
    }

    static int64_t schedule(void* context, size_t reason) noexcept {
        auto epoch = static_cast<GCSchedulerDataAdaptive*>(context)->scheduleGC_();
        // ScheduleReason reserves the top values for manual and timer requests.
        ScheduleReason::byAllocation(reason).log();
        return epoch;
    }

    static void assist(void* context, int64_t epoch) noexcept {
        RuntimeLogWarning({kTagGC, logging::Tag::kGCScheduler}, "Pausing the mutators until epoch %" PRId64 " is done", epoch);
        static_cast<GCSchedulerDataAdaptive*>(context)->mutatorAssists_.requestAssists(epoch);
    }

    void reset(int64_t epoch, size_t live, bool tune) noexcept {
        auto target = Kotlin_Rust_schedulerFinish(
                &pacer_, epoch, live, config_.targetHeapBytes.load(), tune ? config_.targetHeapUtilization.load() : 0.0,
                config_.minHeapBytes.load(), config_.maxHeapBytes.load(), config_.heapTriggerCoefficient.load());
        if (tune) config_.targetHeapBytes.store(static_cast<int64_t>(target));
    }

    GCSchedulerConfig& config_;
    std::function<int64_t()> scheduleGC_;
    RustAssists mutatorAssists_;
    RustPacer pacer_;
};

} // namespace kotlin::gcScheduler::internal
