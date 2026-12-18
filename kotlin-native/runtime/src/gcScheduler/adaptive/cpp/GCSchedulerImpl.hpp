/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#pragma once

#include "gcScheduler/GCScheduler.hpp"

#include "mm/AppStateTracking.hpp"
#include "gcScheduler/GCSchedulerConfig.hpp"
#include "mm/GlobalData.hpp"
#ifdef KONAN_RUST_RUNTIME
#include "RustPacer.hpp"
#else
#include "gcScheduler/HeapGrowthController.hpp"
#include "Logging.hpp"
#include "gcScheduler/MutatorAssists.hpp"
#include "gcScheduler/RegularIntervalPacer.hpp"
#include "RepeatedTimer.hpp"
#include "mm/SafePoint.hpp"
#include "gcScheduler/EpochScheduler.hpp"
#endif
#include "mm/ThreadData.hpp"

namespace kotlin::gcScheduler {

#ifdef KONAN_RUST_RUNTIME
class GCScheduler::ThreadData::Impl : private Pinned {
public:
    Impl(GCScheduler& scheduler, mm::ThreadData& thread) noexcept;
    void safePoint() noexcept { internal::Kotlin_Rust_schedulerPoll(scheduler_, thread_.suspensionData().stateAddress()); }

private:
    internal::RustPacerState* const scheduler_;
    mm::ThreadData& thread_;
};
#else
namespace internal {
template <typename Clock>
class GCSchedulerDataAdaptive;
}

class GCScheduler::ThreadData::Impl : private Pinned {
public:
    Impl(GCScheduler& scheduler, mm::ThreadData& thread) noexcept;

    internal::GCSchedulerDataAdaptive<steady_clock>& scheduler() noexcept { return scheduler_; }

    internal::MutatorAssists::ThreadData& mutatorAssists() noexcept { return mutatorAssists_; }

private:
    internal::GCSchedulerDataAdaptive<steady_clock>& scheduler_;
    internal::MutatorAssists::ThreadData mutatorAssists_;
};

namespace internal {

template <typename Clock>
class GCSchedulerDataAdaptive {
public:
    GCSchedulerDataAdaptive(GCSchedulerConfig& config, std::function<int64_t()> scheduleGC) noexcept :
        config_(config),
        scheduleGC_(std::move(scheduleGC)),
        appStateTracking_(mm::GlobalData::Instance().appStateTracking()),
        heapGrowthController_(config),
        regularIntervalPacer_(config),
        timer_("GC Timer thread", config_.regularGcInterval(), [this] {
            if (appStateTracking_.state() == mm::AppStateTracking::State::kBackground) {
                return;
            }
            if (regularIntervalPacer_.NeedsGC()) {
                scheduleGC_.scheduleNextEpochIfNotInProgress(ScheduleReason::byTimer());
            }
        }) {
        RuntimeLogInfo({kTagGC}, "Adaptive GC scheduler initialized");
    }

    void onGCStart() noexcept {
        regularIntervalPacer_.OnPerformFullGC();
        timer_.restart(config_.regularGcInterval());
    }

    void setAllocatedBytes(size_t bytes) noexcept {
        auto boundary = heapGrowthController_.boundaryForHeapSize(bytes);
        switch (boundary) {
            case HeapGrowthController::MemoryBoundary::kNone:
                return;
            case HeapGrowthController::MemoryBoundary::kTrigger:
                scheduleGC_.scheduleNextEpochIfNotInProgress(ScheduleReason::byAllocation(bytes));
                return;
            case HeapGrowthController::MemoryBoundary::kTarget:
                auto epoch = scheduleGC_.scheduleNextEpochIfNotInProgress(ScheduleReason::byAllocation(bytes));
                RuntimeLogWarning({kTagGC, logging::Tag::kGCScheduler}, "Pausing the mutators until epoch %" PRId64 " is done", epoch);
                mutatorAssists_.requestAssists(epoch);
                return;
        }
    }

    void onGCFinish(int64_t epoch, size_t bytes) noexcept {
        scheduleGC_.onGCFinish(epoch);
        heapGrowthController_.updateBoundaries(bytes);
        // Must wait for all mutators to be released. GC thread cannot continue.
        // This is the contract between GC and mutators. With regular native state
        // each mutator must check that GC is not doing something. Here GC must check
        // that each mutator has done all it needs.
        mutatorAssists_.completeEpoch(epoch, [](mm::ThreadData& threadData) noexcept -> MutatorAssists::ThreadData& {
            return threadData.gcScheduler().impl().mutatorAssists();
        });
    }

    int64_t scheduleManually() noexcept { return scheduleGC_.scheduleNextEpoch(ScheduleReason::manually()); }

    MutatorAssists& mutatorAssists() noexcept { return mutatorAssists_; }

private:
    GCSchedulerConfig& config_;
    EpochScheduler scheduleGC_;
    mm::AppStateTracking& appStateTracking_;
    HeapGrowthController heapGrowthController_;
    RegularIntervalPacer<Clock> regularIntervalPacer_;
    RepeatedTimer<Clock> timer_;
    MutatorAssists mutatorAssists_;
};

} // namespace internal
#endif

class GCScheduler::Impl : private Pinned {
#ifdef KONAN_RUST_RUNTIME
    using Scheduler = internal::RustPacer;
#else
    using Scheduler = internal::GCSchedulerDataAdaptive<steady_clock>;
#endif

public:
    explicit Impl(GCSchedulerConfig& config) noexcept;

    Scheduler& impl() noexcept { return impl_; }

private:
    Scheduler impl_;
};

} // namespace kotlin::gcScheduler
