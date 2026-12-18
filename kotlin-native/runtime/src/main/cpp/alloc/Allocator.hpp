/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#pragma once

#include <atomic>
#include <cstdint>
#include <memory>

#include "gc/GC.hpp"
#include "gc/GCStatistics.hpp"
#include "Utils.hpp"
#include "Memory.h"

namespace kotlin::alloc {

// TODO: Move allocator-specific data and API here.
class Allocator : private Pinned {
public:
    class Impl;

    class ThreadData : private Pinned {
    public:
#ifdef KONAN_RUST_RUNTIME
        struct Mutator;
        // The Rust thread attachment owns the cache for both registered
        // threads and standalone mm::ThreadData.
        explicit ThreadData(Mutator* cache) noexcept : mutator_(cache) {}
        Mutator* mutator() noexcept { return mutator_; }
#else
        class Impl;
        Impl& impl() noexcept { return *impl_; }

        explicit ThreadData(Allocator& allocator) noexcept;
        ~ThreadData();
#endif

        ObjHeader* allocateObject(const TypeInfo* typeInfo) noexcept;
        ArrayHeader* allocateArray(const TypeInfo* typeInfo, uint32_t elements) noexcept;
        mm::ExtraObjectData& allocateExtraObjectData(ObjHeader* object, const TypeInfo* typeInfo) noexcept;
        void destroyUnattachedExtraObjectData(mm::ExtraObjectData& extraObject) noexcept;

        void prepareForGC() noexcept;

        // TODO: Move into AllocatorTestSupport.hpp
        void clearForTests() noexcept;

    private:
#ifdef KONAN_RUST_RUNTIME
        Mutator* mutator_;
#else
        std::unique_ptr<Impl> impl_;
#endif
    };

    Allocator() noexcept;
    ~Allocator();

    Impl& impl() noexcept { return *impl_; }

    void prepareForGC() noexcept;

    // TODO: Move into AllocatorTestSupport.hpp
    void clearForTests() noexcept;

    void TraverseAllocatedObjects(std::function<void(ObjHeader*)> fn) noexcept;

    void TraverseAllocatedExtraObjects(std::function<void(mm::ExtraObjectData*)> fn) noexcept;

    void startFinalizerThreadIfNeeded() noexcept;
    void stopFinalizerThreadIfRunning() noexcept;
    bool finalizersThreadIsRunning() noexcept;

#ifndef KONAN_RUST_RUNTIME
    void configureMainThreadFinalizerProcessor(std::function<void(alloc::RunLoopFinalizerProcessorConfig&)> f) noexcept;
#endif
    bool mainThreadFinalizerProcessorAvailable() noexcept;

#ifdef KONAN_RUST_RUNTIME
    // Pinned for the lifetime of the collector. No allocator callbacks
    // are required between the final suspension and the end of sweep.
    struct RustHeap {
        void* heap;
        void* finalizers;
    };
    RustHeap rustHeap() noexcept;
#else
    void sweep(gc::GCHandle gcHandle) noexcept;
    void scheduleFinalization(gc::GCHandle gcHandle) noexcept;
#endif

private:
    std::unique_ptr<Impl> impl_;
};

void initObjectPool() noexcept;
// Instruct the allocator to free unused resources.
void compactObjectPoolInCurrentThread() noexcept;

gc::GC::ObjectData& objectDataForObject(ObjHeader* object) noexcept;
ObjHeader* objectForObjectData(gc::GC::ObjectData& objectData) noexcept;

// This does not take into account how much storage did the underlying allocator reserved.
size_t allocatedHeapSize(ObjHeader* object) noexcept;

size_t allocatedBytes() noexcept;

void destroyExtraObjectData(mm::ExtraObjectData& extraObject) noexcept;
} // namespace kotlin::alloc
