/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>

#include "mm/ExtraObjectData.hpp"
#include "gcScheduler/GCScheduler.hpp"
#include "concurrent/Mutex.hpp"
#include "ReferenceOps.hpp"
#include "alloc/RunLoopFinalizerProcessor.hpp"
#include "TypeLayout.hpp"
#include "Utils.hpp"

namespace kotlin {

namespace alloc {
class Allocator;
}

namespace mm {
class ThreadData;
}

namespace gc {

class GC : private Pinned {
public:
    class Impl;

    class ThreadData : private Pinned {
    public:
#ifdef KONAN_RUST_RUNTIME
        // Rust publishes barrier work directly to the collector.
        ThreadData() noexcept = default;
#else
        class Impl;

        ThreadData(GC& gc, mm::ThreadData& threadData) noexcept;
        ~ThreadData();

        Impl& impl() noexcept { return *impl_; }

        void OnSuspendForGC() noexcept;

        void safePoint() noexcept;

        void onThreadRegistration() noexcept;
#endif

        void onAllocation(ObjHeader* object) noexcept;

#ifndef KONAN_RUST_RUNTIME
    private:
        std::unique_ptr<Impl> impl_;
#endif
    };

    // Header to be placed before each heap object. GC will use this to keep its data if needed.
    // This is used via `type_layout::descriptor_t`, which is specialized below.
    // If GC doesn't need any data, it can make `size()` return 0 and `alignment()`
    // return 1.
    // Note: GC does not deinitialize `ObjectData`, so the implementations must ensure that
    //       the destructor is a trivial one.
    class ObjectData;

    GC(alloc::Allocator& allocator, gcScheduler::GCScheduler& gcScheduler) noexcept;
    ~GC();

    Impl& impl() noexcept { return *impl_; }

    void ClearForTests() noexcept;

    static void processObjectInMark(void* state, ObjHeader* object) noexcept;
    static void processArrayInMark(void* state, ArrayHeader* array) noexcept;

    // TODO: These should exist only in the scheduler.
    int64_t Schedule() noexcept;
    void WaitFinished(int64_t epoch) noexcept;
    void WaitFinalizers(int64_t epoch) noexcept;

#ifndef KONAN_RUST_RUNTIME
    auto gcLock() noexcept { return std::unique_lock{gcLock_}; }
#endif

    void onEpochFinalized(int64_t epoch) noexcept;

private:
    std::unique_ptr<Impl> impl_;
#ifdef KONAN_RUST_RUNTIME
    // Keep GC and GlobalData layout compatible with shared runtime modules.
    // The Rust collector owns the actual lock in gc/lock.rs.
    using LockLayout = ThreadStateAware<std::mutex>;
    alignas(LockLayout) [[maybe_unused]] std::byte padding_[sizeof(LockLayout)];
#else
    ThreadStateAware<std::mutex> gcLock_{};
#endif
};

void beforeHeapRefUpdate(mm::DirectRefAccessor ref, ObjHeader* value, bool loadAtomic) noexcept;
OBJ_GETTER(weakRefReadBarrier, std_support::atomic_ref<ObjHeader*> weakReferee) noexcept;

bool isMarked(ObjHeader* object) noexcept;

// This will drop the mark bit if it was set and return `true`.
// If the mark bit was unset, this will return `false`.
bool tryResetMark(GC::ObjectData& objectData) noexcept;

namespace barriers {

class ExternalRCRefReleaseGuard : MoveOnly {
    class Impl;

public:
    static bool isNoop();

    ExternalRCRefReleaseGuard(mm::DirectRefAccessor ref) noexcept;
    ExternalRCRefReleaseGuard(ExternalRCRefReleaseGuard&& other) noexcept;
    ~ExternalRCRefReleaseGuard() noexcept;

    ExternalRCRefReleaseGuard& operator=(ExternalRCRefReleaseGuard&& other) noexcept;

private:
    FlatPImpl<Impl, 32> impl_;
};

} // namespace barriers

} // namespace gc

template <>
struct type_layout::descriptor<gc::GC::ObjectData> {
    struct type {
        using value_type = gc::GC::ObjectData;

        static uint64_t size() noexcept;
        static size_t alignment() noexcept;

        static value_type* construct(uint8_t* ptr) noexcept;
    };
};

} // namespace kotlin
