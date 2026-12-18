/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include "gcScheduler/HeapGrowthController.hpp"

namespace kotlin::gcScheduler::internal {

// Shared with pacer.rs. Only Rust accesses these words, atomically, after initialization.
struct Pacer {
    size_t target;
    size_t trigger;
    size_t state;
};

extern "C" size_t Kotlin_Rust_resetPacer(
        Pacer*, size_t live, size_t target, double utilization, size_t min, size_t max, double coefficient) noexcept;
extern "C" uint8_t Kotlin_Rust_heapPressure(const Pacer*, size_t bytes, bool assists) noexcept;

class RustPacer : private Pinned {
public:
    using MemoryBoundary = HeapGrowthController::MemoryBoundary;
    static_assert(static_cast<int>(MemoryBoundary::kNone) == 0 && static_cast<int>(MemoryBoundary::kTrigger) == 1 &&
                  static_cast<int>(MemoryBoundary::kTarget) == 2);

    explicit RustPacer(GCSchedulerConfig& config) noexcept : config_(config) { reset(0, false); }

    MemoryBoundary boundaryForHeapSize(size_t bytes) noexcept {
        return static_cast<MemoryBoundary>(Kotlin_Rust_heapPressure(&pacer_, bytes, config_.mutatorAssists()));
    }

    void updateBoundaries(size_t live) noexcept { reset(live, config_.autoTune.load()); }

private:
    void reset(size_t live, bool tune) noexcept {
        auto target = Kotlin_Rust_resetPacer(
                &pacer_, live, config_.targetHeapBytes.load(), tune ? config_.targetHeapUtilization.load() : 0.0,
                config_.minHeapBytes.load(), config_.maxHeapBytes.load(), config_.heapTriggerCoefficient.load());
        if (tune) config_.targetHeapBytes.store(static_cast<int64_t>(target));
    }

    Pacer pacer_{};
    GCSchedulerConfig& config_;
};

} // namespace kotlin::gcScheduler::internal
