/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <atomic>

#include "gc/GC.hpp"

namespace kotlin::gc {

struct RustCollector;

// The Rust allocator places this word immediately before each heap object.
// A null link means unmarked. Mutators and the marker compete to claim the link.
class GC::ObjectData {
public:
    // Rust owns the link. Shared C++ accessors use atomic_ref so there
    // is no std::atomic lifetime to start for each recycled object.
    ObjHeader* next;
};

static_assert(std::atomic<ObjHeader*>::is_always_lock_free);
static_assert(alignof(GC::ObjectData) == alignof(void*));
static_assert(sizeof(GC::ObjectData) == sizeof(void*));
static_assert(std::is_trivial_v<GC::ObjectData> && std::is_standard_layout_v<GC::ObjectData>);

class GC::Impl : private Pinned {
public:
    Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept;

    RustCollector* const collector;
};

} // namespace kotlin::gc
