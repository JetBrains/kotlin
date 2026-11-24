/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#pragma once

#include "Barriers.hpp"
#include "CompilerConstants.hpp"
#include "ConcurrentMark.hpp"
#include "CmsGCTraits.hpp"
#if KONAN_DELTA_MAIN_STACK_MAPS
#include "DeltaMainStackMap.hpp"
#endif
#include "gc/GC.hpp"
#include "gc/GCState.hpp"
#include "gc/MainGCThread.hpp"

namespace kotlin {
namespace gc {

// Concurrent mark & sweep. The GC runs in a separate thread, finalizers run in another thread of their own.
class GC::Impl : private Pinned {
public:
    Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& gcScheduler, bool mutatorsCooperate, size_t auxGCThreads) noexcept :
        gcThread_(state_, allocator, gcScheduler, mark_) {
        RuntimeAssert(!mutatorsCooperate, "Cooperative mutators aren't supported yet");
        RuntimeAssert(auxGCThreads == 0, "Auxiliary GC threads aren't supported yet");
    }

    GCStateHolder state_;
    mark::ConcurrentMark mark_{};
    internal::MainGCThread<internal::CmsGCTraits> gcThread_;
#if KONAN_DELTA_MAIN_STACK_MAPS
    stackMap::DeltaMainStackMap stackMap_;
#endif
};

class GC::ThreadData::Impl : private Pinned {
public:
#if KONAN_DELTA_MAIN_STACK_MAPS
    Impl(mark::ConcurrentMark& mark, mm::ThreadData& threadData, stackMap::DeltaMainStackMap& stackMap) noexcept : mark_(mark, threadData),
        stackMap_(stackMap){}
#else
    Impl(mark::ConcurrentMark& mark, mm::ThreadData& threadData) noexcept : mark_(mark, threadData) {}
#endif

    barriers::BarriersThreadData barriers_;
    mark::ConcurrentMark::ThreadData mark_;
#if KONAN_DELTA_MAIN_STACK_MAPS
    stackMap::DeltaMainStackMap& stackMap_;
#endif
};

} // namespace gc
} // namespace kotlin
