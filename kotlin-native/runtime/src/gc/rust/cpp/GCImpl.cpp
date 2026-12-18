/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "GCImpl.hpp"

#include "CallsChecker.hpp"
#include "alloc/Allocator.hpp"
#include "gc/GCStatistics.hpp"
#include "mm/ThreadData.hpp"
#include "mm/ThreadSuspension.hpp"
#include "mm/GlobalData.hpp"

using namespace kotlin;

extern "C" int64_t Kotlin_rust_gc_schedule(const gc::internal::Epochs* epochs) noexcept;
extern "C" int64_t Kotlin_rust_gc_next(const gc::internal::Epochs* epochs) noexcept;
extern "C" void Kotlin_rust_gc_waitFinished(const gc::internal::Epochs* epochs, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_waitFinalized(const gc::internal::Epochs* epochs, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_finalized(const gc::internal::Epochs* epochs, int64_t epoch) noexcept;
extern "C" void Kotlin_rust_gc_shutdown(const gc::internal::Epochs* epochs) noexcept;
extern "C" void Kotlin_rust_gc_collect(
        gc::GC::Impl* collector, gc::GCHandle* handle, const gc::internal::Epochs* epochs, int64_t epoch) noexcept;

extern "C" void Kotlin_rust_gc_trace(void* head, ObjHeader* object, const TypeInfo* typeInfo) noexcept;

struct RustMarkResult {
    uint64_t marked;
    bool suspended;
    bool closed;
};
extern "C" RustMarkResult Kotlin_rust_gc_mark(gc::GCHandle* handle, ObjHeader* head) noexcept;

#ifdef KONAN_RUST_CMS
extern "C" const bool Kotlin_Rust_concurrentMark = true;
extern "C" void Kotlin_rust_gc_onAllocation(ObjHeader* object) noexcept;
extern "C" void Kotlin_rust_gc_beforeStore(ObjHeader** slot) noexcept;
extern "C" ObjHeader* Kotlin_rust_gc_weakRead(ObjHeader* object) noexcept;
#else
extern "C" const bool Kotlin_Rust_concurrentMark = false;
#endif

static_assert(OBJECT_TAG_MASK == 3 && OBJECT_TAG_HEAP == 0);

extern "C" void Kotlin_rust_gc_park(const gc::internal::EpochEvent* event, int64_t minimum) noexcept {
    auto& waiters = *event->waiters;
    std::unique_lock lock(waiters.mutex);
    waiters.condition.wait(lock, [=] {
        auto value = event->value.load(std::memory_order_acquire);
        return value < 0 || value >= minimum;
    });
}

extern "C" void Kotlin_rust_gc_wake(const gc::internal::EpochEvent* event) noexcept {
    // Pair with the predicate check in park. A waiter must see the new
    // value or have entered the condition variable before notification.
    auto& waiters = *event->waiters;
    std::lock_guard lock(waiters.mutex);
    waiters.condition.notify_all();
}

gc::GC::Impl::Impl(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept :
    allocator_(allocator), scheduler_(scheduler), thread_(std::string_view("Main GC thread"), [this] {
        RuntimeLogInfo({kTagGC}, "Initializing Rust %s GC.", Kotlin_Rust_concurrentMark ? "concurrent" : "stop-the-world");
        while (auto epoch = Kotlin_rust_gc_next(&epochs_)) {
            auto lock = mm::GlobalData::Instance().gc().gcLock();
            auto handle = GCHandle::create(epoch);
            Kotlin_rust_gc_collect(this, &handle, &epochs_, epoch);
        }
    }) {}

extern "C" void Kotlin_rust_gc_suspend(gc::GCHandle* handle, const char* reason) noexcept {
    mm::RequestThreadsSuspension(reason);
    handle->suspensionRequested();
    mm::WaitForThreadsSuspension();
    handle->threadsAreSuspended();
}

extern "C" void Kotlin_rust_gc_resume(gc::GCHandle* handle) noexcept {
    mm::ResumeThreads();
    handle->threadsAreResumed();
}

extern "C" void Kotlin_rust_gc_onStart(gc::GC::Impl* collector) noexcept {
    collector->scheduler_.onGCStart();
}

extern "C" bool Kotlin_rust_gc_withMarkScope(gc::GCHandle* handle, ObjHeader* head) noexcept {
    auto scope = handle->mark();
    auto result = Kotlin_rust_gc_mark(handle, head);
    RuntimeAssert(result.closed, "Pending mark work after suspended drain");
    scope.addObjects(result.marked);
    return result.suspended;
}

extern "C" void Kotlin_rust_gc_detach(gc::GC::Impl* collector) noexcept {
    for (auto& thread : mm::ThreadRegistry::Instance().LockForIter()) {
        thread.allocator().prepareForGC();
    }
    collector->allocator_.prepareForGC();
}

extern "C" void Kotlin_rust_gc_sweep(gc::GC::Impl* collector, gc::GCHandle* handle) noexcept {
    collector->allocator_.sweep(*handle);
    collector->scheduler_.onGCFinish(handle->getEpoch(), handle->getKeptSizeBytes());
}

extern "C" void Kotlin_rust_gc_finalize(gc::GC::Impl* collector, gc::GCHandle* handle) noexcept {
    handle->finished();
    collector->allocator_.scheduleFinalization(*handle);
}

gc::GC::GC(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept :
    impl_(std::make_unique<Impl>(allocator, scheduler)) {}

gc::GC::~GC() {
    Kotlin_rust_gc_shutdown(&impl_->epochs_);
}

void gc::GC::ClearForTests() noexcept {
    GCHandle::ClearForTests();
}

int64_t gc::GC::Schedule() noexcept {
    CallsCheckerIgnoreGuard callsCheckerIgnoreGuard;
    return Kotlin_rust_gc_schedule(&impl_->epochs_);
}

void gc::GC::WaitFinished(int64_t epoch) noexcept {
    Kotlin_rust_gc_waitFinished(&impl_->epochs_, epoch);
}

void gc::GC::WaitFinalizers(int64_t epoch) noexcept {
    Kotlin_rust_gc_waitFinalized(&impl_->epochs_, epoch);
}

void gc::GC::onEpochFinalized(int64_t epoch) noexcept {
    GCHandle::getByEpoch(epoch).finalizersDone();
    Kotlin_rust_gc_finalized(&impl_->epochs_, epoch);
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
