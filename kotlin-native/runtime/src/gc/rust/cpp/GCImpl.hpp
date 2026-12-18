/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <atomic>
#include <condition_variable>
#include <mutex>

#include "concurrent/UtilityThread.hpp"
#include "gc/GC.hpp"

namespace kotlin::gc {

namespace internal {

// Only the blocking slow path uses a mutex and condition variable.
// Rust owns scheduling and all transitions of the counters in gc/cycle.rs.
struct EpochWaiters : Pinned {
    std::mutex mutex;
    std::condition_variable condition;
};

struct EpochEvent {
    std::atomic<int64_t> value;
    EpochWaiters* waiters;
};

struct Epochs {
    EpochEvent requests;
    EpochEvent finished;
    EpochEvent finalized;
};

static_assert(std::atomic<int64_t>::is_always_lock_free);
static_assert(offsetof(EpochEvent, waiters) == 8 && sizeof(EpochEvent) == 16);
static_assert(alignof(EpochEvent) == 8 && sizeof(Epochs) == 48);

} // namespace internal

// The Rust allocator places this word immediately before each heap object.
// A null link means unmarked. Mutators and the marker compete to claim the link.
class GC::ObjectData {
public:
    std::atomic<ObjHeader*> next = nullptr;
};

static_assert(std::atomic<ObjHeader*>::is_always_lock_free);
static_assert(alignof(GC::ObjectData) == alignof(void*));
static_assert(sizeof(GC::ObjectData) == sizeof(void*));
static_assert(std::is_trivially_destructible_v<GC::ObjectData>);

class GC::Impl : private Pinned {
    internal::EpochWaiters requested_;
    internal::EpochWaiters finished_;
    internal::EpochWaiters finalized_;

public:
    Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept;

    internal::Epochs epochs_{{0, &requested_}, {0, &finished_}, {0, &finalized_}};
    alloc::Allocator& allocator_;
    gcScheduler::GCScheduler& scheduler_;

private:
    // Join the collector before destroying its wait queues or registry lock.
    UtilityThread thread_;
};

class GC::ThreadData::Impl {};

} // namespace kotlin::gc
