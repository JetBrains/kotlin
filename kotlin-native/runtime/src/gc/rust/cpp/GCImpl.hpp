/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <atomic>
#include <shared_mutex>

#include "gc/GC.hpp"
#include "gc/MainGCThread.hpp"

namespace kotlin::gc {

namespace internal {

// MainGCThread owns thread suspension, scheduling, sweeping and finalization.
struct RustGCTraits {
#ifdef KONAN_RUST_CMS
    static constexpr auto kName = "Rust concurrent mark & sweep";
    static constexpr bool kConcurrentSweep = true;
#else
    static constexpr auto kName = "Rust stop-the-world mark & sweep";
    static constexpr bool kConcurrentSweep = false;
#endif

    class Mark {
    public:
        void setupBeforeSTW(GCHandle handle) noexcept { handle_ = handle; }
        void markInSTW() noexcept;
        void requestShutdown() noexcept {}
#ifdef KONAN_RUST_CMS
        auto guardExternalRelease() noexcept { return std::shared_lock{externalRootsMutex_}; }
#endif

    private:
        GCHandle handle_ = GCHandle::invalid();
#ifdef KONAN_RUST_CMS
        RWSpinLock externalRootsMutex_;
#endif
    };
};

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
public:
    Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept : thread_(state_, allocator, scheduler, mark_) {}

    GCStateHolder state_;
    internal::RustGCTraits::Mark mark_;
    internal::MainGCThread<internal::RustGCTraits> thread_;
};

class GC::ThreadData::Impl {};
#ifdef KONAN_RUST_CMS
class barriers::ExternalRCRefReleaseGuard::Impl : MoveOnly {
public:
    explicit Impl(mm::DirectRefAccessor ref) noexcept;
    Impl(Impl&&) = default;
    Impl& operator=(Impl&&) = default;

private:
    std::shared_lock<RWSpinLock> externalRoots_{};
    ThreadStateGuard state_{};
};
#else
class barriers::ExternalRCRefReleaseGuard::Impl {};
#endif

} // namespace kotlin::gc
