/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "GCImpl.hpp"

#include <cerrno>
#include <pthread.h>
#include <time.h>

#include "alloc/Allocator.hpp"
#include "gc/GCStatistics.hpp"
#include "mm/GlobalData.hpp"

using namespace kotlin;

// The no_std pthread bindings in rust/sync.rs use opaque, aligned storage.
// Catch incompatible platform headers when building the target runtime.
static_assert(sizeof(pthread_t) == 8 && EBUSY == 16);
static_assert(sizeof(std::atomic<bool>) == 1 && alignof(std::atomic<bool>) == 1 && std::atomic<bool>::is_always_lock_free);
static_assert(sizeof(pthread_mutex_t) <= 64 && alignof(pthread_mutex_t) <= 8);
static_assert(sizeof(pthread_cond_t) <= 64 && alignof(pthread_cond_t) <= 8);
static_assert(sizeof(timespec) == 16 && offsetof(timespec, tv_nsec) == 8);
#if defined(__APPLE__)
static_assert(ETIMEDOUT == 60);
#else
static_assert(ETIMEDOUT == 110 && CLOCK_MONOTONIC == 1);
static_assert(sizeof(pthread_condattr_t) <= 8 && alignof(pthread_condattr_t) <= 8);
#endif

using gcScheduler::GCSchedulerConfig;
// The Kotlin API and all schedulers share these fields via pacer/config.rs.
static_assert(sizeof(GCSchedulerConfig) == 64 && alignof(GCSchedulerConfig) == 8);
static_assert(offsetof(GCSchedulerConfig, autoTune) == 0);
static_assert(offsetof(GCSchedulerConfig, regularGcIntervalMicroseconds) == 8);
static_assert(offsetof(GCSchedulerConfig, targetHeapBytes) == 16);
static_assert(offsetof(GCSchedulerConfig, targetHeapUtilization) == 24);
static_assert(offsetof(GCSchedulerConfig, minHeapBytes) == 32);
static_assert(offsetof(GCSchedulerConfig, maxHeapBytes) == 40);
static_assert(offsetof(GCSchedulerConfig, heapTriggerCoefficient) == 48);
static_assert(offsetof(GCSchedulerConfig, mutatorAssistsImpl) == 56);
static_assert(std::atomic<bool>::is_always_lock_free && sizeof(std::atomic<bool>) == 1);
static_assert(std::atomic<int64_t>::is_always_lock_free && sizeof(std::atomic<int64_t>) == 8);
static_assert(std::atomic<double>::is_always_lock_free && sizeof(std::atomic<double>) == 8);
static_assert(sizeof(decltype(GCSchedulerConfig::mutatorAssistsImpl)) == 4);
static_assert(static_cast<int>(GCSchedulerConfig::MutatorAssists::kDefault) == 0);
static_assert(static_cast<int>(GCSchedulerConfig::MutatorAssists::kEnable) == 1);
static_assert(static_cast<int>(GCSchedulerConfig::MutatorAssists::kDisable) == 2);

extern "C" void Kotlin_Rust_installSchedulerConfig(GCSchedulerConfig*) noexcept;
extern "C" gc::RustCollector* Kotlin_rust_gc_create(alloc::Allocator* allocator, gcScheduler::GCScheduler* scheduler) noexcept;
extern "C" void Kotlin_rust_gc_destroy(gc::RustCollector* collector) noexcept;
extern "C" void Kotlin_rust_gc_register(gc::RustCollector* collector) noexcept;
extern "C" int64_t Kotlin_rust_gc_schedule(const gc::RustCollector* collector) noexcept;
extern "C" void Kotlin_rust_gc_waitFinished(const gc::RustCollector* collector, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_waitFinalized(const gc::RustCollector* collector, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_finalized(const gc::RustCollector* collector, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_trace(void* head, ObjHeader* object, const TypeInfo* typeInfo) noexcept;

#ifdef KONAN_RUST_CMS
extern "C" const bool Kotlin_Rust_concurrentMark = true;
extern "C" void Kotlin_rust_gc_onAllocation(ObjHeader* object) noexcept;
extern "C" void Kotlin_rust_gc_beforeStore(ObjHeader** slot) noexcept;
extern "C" ObjHeader* Kotlin_rust_gc_weakRead(ObjHeader* object) noexcept;
#else
extern "C" const bool Kotlin_Rust_concurrentMark = false;
#endif

static_assert(OBJECT_TAG_MASK == 3 && OBJECT_TAG_HEAP == 0);

gc::GC::Impl::Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept :
    collector(Kotlin_rust_gc_create(&allocator, &scheduler)) {}

// Mirrored by Runtime in rust/gc/cycle.rs. Borrow these addresses once,
// after GlobalData initialization. All owners outlive the collector.
struct RustGCContext {
    alloc::Allocator::RustHeap heap;
    const std::atomic<mm::GlobalsRegistry::Block*>* globals;
    mm::ExternalRCRefImpl* head;
    mm::ExternalRCRefImpl* tail;
    const mm::ExternalRCRefRegistry::Chain* storage;
    std::atomic<bool>* consumer;
    bool disposeOnMain;
};
static_assert(sizeof(RustGCContext) == 64 && offsetof(RustGCContext, disposeOnMain) == 56);

extern "C" void Kotlin_rust_gc_waitInitialized(alloc::Allocator* allocator, RustGCContext* context) noexcept {
    mm::waitGlobalDataInitialized();
    auto& refs = mm::ExternalRCRefRegistry::instance();
    *context = {
            allocator->rustHeap(), mm::GlobalsRegistry::Instance().publishedBlocks(), refs.rootsHead(), refs.rootsTail(),
            refs.storage(), refs.consumerLock(), compiler::objcDisposeOnMain()};
}

// The shared manual and aggressive schedulers do nothing on GC start.
extern "C" void Kotlin_rust_gc_legacyFinish(gcScheduler::GCScheduler* scheduler, int64_t epoch, size_t keptBytes) noexcept {
    scheduler->onGCFinish(epoch, keptBytes);
}

gc::GC::GC(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept :
    impl_(std::make_unique<Impl>(allocator, scheduler)) {
    if (this == &mm::GlobalData::Instance().gc()) {
        Kotlin_Rust_installSchedulerConfig(&scheduler.config());
        Kotlin_rust_gc_register(impl_->collector);
    }
}

gc::GC::~GC() {
    Kotlin_rust_gc_destroy(impl_->collector);
}

void gc::GC::ClearForTests() noexcept {
    GCHandle::ClearForTests();
}

int64_t gc::GC::Schedule() noexcept {
    return Kotlin_rust_gc_schedule(impl_->collector);
}

void gc::GC::WaitFinished(int64_t epoch) noexcept {
    Kotlin_rust_gc_waitFinished(impl_->collector, epoch);
}

void gc::GC::WaitFinalizers(int64_t epoch) noexcept {
    Kotlin_rust_gc_waitFinalized(impl_->collector, epoch);
}

void gc::GC::onEpochFinalized(int64_t epoch) noexcept {
    Kotlin_rust_gc_finalized(impl_->collector, epoch);
}

void gc::GC::processObjectInMark(void* state, ObjHeader* object) noexcept {
    Kotlin_rust_gc_trace(state, object, object->type_info());
}

void gc::GC::processArrayInMark(void* state, ArrayHeader* array) noexcept {
    Kotlin_rust_gc_trace(state, array->obj(), array->type_info());
}

bool gc::isMarked(ObjHeader* object) noexcept {
    return alloc::objectDataForObject(object).next.load(std::memory_order_relaxed) != nullptr;
}

PERFORMANCE_INLINE bool gc::tryResetMark(GC::ObjectData& objectData) noexcept {
    return objectData.next.exchange(nullptr, std::memory_order_relaxed) != nullptr;
}

ALWAYS_INLINE uint64_t type_layout::descriptor<gc::GC::ObjectData>::type::size() noexcept {
    return sizeof(gc::GC::ObjectData);
}

ALWAYS_INLINE size_t type_layout::descriptor<gc::GC::ObjectData>::type::alignment() noexcept {
    return alignof(gc::GC::ObjectData);
}

ALWAYS_INLINE gc::GC::ObjectData* type_layout::descriptor<gc::GC::ObjectData>::type::construct(uint8_t* ptr) noexcept {
    return new (ptr) gc::GC::ObjectData();
}

// The Rust barriers use a single published stack, with no thread-local buffers to flush.
gc::GC::ThreadData::ThreadData(GC&, mm::ThreadData&) noexcept {}
gc::GC::ThreadData::~ThreadData() = default;
void gc::GC::ThreadData::OnSuspendForGC() noexcept {}
void gc::GC::ThreadData::safePoint() noexcept {}
void gc::GC::ThreadData::onThreadRegistration() noexcept {}

#ifdef KONAN_RUST_CMS
PERFORMANCE_INLINE void gc::GC::ThreadData::onAllocation(ObjHeader* object) noexcept {
    Kotlin_rust_gc_onAllocation(object);
}

PERFORMANCE_INLINE void gc::beforeHeapRefUpdate(mm::DirectRefAccessor ref, ObjHeader*, bool) noexcept {
    Kotlin_rust_gc_beforeStore(ref.location());
}

PERFORMANCE_INLINE OBJ_GETTER(gc::weakRefReadBarrier, std_support::atomic_ref<ObjHeader*> weakReferee) noexcept {
    RETURN_OBJ(Kotlin_rust_gc_weakRead(weakReferee.load(std::memory_order_acquire)));
}
#else
ALWAYS_INLINE void gc::GC::ThreadData::onAllocation(ObjHeader*) noexcept {}
ALWAYS_INLINE void gc::beforeHeapRefUpdate(mm::DirectRefAccessor, ObjHeader*, bool) noexcept {}

ALWAYS_INLINE OBJ_GETTER(gc::weakRefReadBarrier, std_support::atomic_ref<ObjHeader*> weakReferee) noexcept {
    RETURN_OBJ(weakReferee.load(std::memory_order_relaxed));
}
#endif
