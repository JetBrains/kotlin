/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "GCImpl.hpp"

#include "CompilerConstants.hpp"

using namespace kotlin;

struct RustThreadRootCounts {
    uint64_t stack;
    uint64_t tls;
};

// gc.rs owns the mark stack. Its head is an ObjHeader*, initially null.
extern "C" RustThreadRootCounts Kotlin_rust_gc_scanThread(
        ObjHeader** head, const FrameOverlay* frame, ObjHeader* const* tls, size_t tlsSize) noexcept;
extern "C" void Kotlin_rust_gc_enqueue(ObjHeader** head, ObjHeader* object) noexcept;
extern "C" void Kotlin_rust_gc_trace(void* head, ObjHeader* object, const TypeInfo* typeInfo) noexcept;
extern "C" uint64_t Kotlin_rust_gc_drain(ObjHeader* head, ObjHeader* (*weakRef)(mm::ExtraObjectData*)) noexcept;

#ifdef KONAN_RUST_CMS
extern "C" const bool Kotlin_Rust_concurrentMark = true;
extern "C" void Kotlin_rust_gc_beginMark() noexcept;
struct RustMarkResult {
    uint64_t marked;
    bool suspended;
    bool closed;
};
extern "C" RustMarkResult Kotlin_rust_gc_markConcurrent(
        ObjHeader* roots, ObjHeader* (*weakRef)(mm::ExtraObjectData*), uint32_t attempts,
        gc::GCHandle* handle, void (*suspend)(gc::GCHandle*)) noexcept;
extern "C" void Kotlin_rust_gc_endMark() noexcept;
extern "C" void Kotlin_rust_gc_onAllocation(ObjHeader* object) noexcept;
extern "C" void Kotlin_rust_gc_beforeStore(ObjHeader** slot) noexcept;
extern "C" ObjHeader* Kotlin_rust_gc_weakRead(ObjHeader* object) noexcept;
#else
extern "C" const bool Kotlin_Rust_concurrentMark = false;
#endif

static_assert(OBJECT_TAG_MASK == 3 && OBJECT_TAG_HEAP == 0);

namespace {

struct GlobalRootTraits {
    using MarkQueue = ObjHeader*;

    static void tryEnqueue(MarkQueue& head, ObjHeader* object) noexcept { Kotlin_rust_gc_enqueue(&head, object); }

    // Permanent and stack objects are roots without mark words. Visit their fields in place.
    static void processInMark(MarkQueue& head, ObjHeader* object) noexcept { Kotlin_rust_gc_trace(&head, object, object->type_info()); }
};

ObjHeader* weakRef(mm::ExtraObjectData* data) noexcept {
    return data->GetRegularWeakReferenceImpl();
}

} // namespace

void gc::internal::RustGCTraits::Mark::markInSTW() noexcept {
    ObjHeader* head = nullptr;
    // Keep thread registration locked while borrowing frame and TLS storage.
    // Every thread must publish before the global and stable roots are visited.
    for (auto& thread : mm::GlobalData::Instance().threadRegistry().LockForIter()) {
        thread.Publish();
        auto scope = handle_.collectThreadRoots(thread);
        auto& tls = thread.tls();
        auto counts = Kotlin_rust_gc_scanThread(&head, thread.shadowStack().getCurrentFrame(), tls.data(), tls.size());
        scope.addStackRoots(counts.stack);
        scope.addThreadLocalRoots(counts.tls);
    }
#ifdef KONAN_RUST_CMS
    {
        // Only unattached threads need this lock. Registered mutators publish
        // deletions through the same barrier as ordinary heap stores.
        std::unique_lock lock(externalRootsMutex_);
        Kotlin_rust_gc_beginMark();
        resumeTheWorld(handle_);
        gc::collectRootSetGlobals<GlobalRootTraits>(handle_, head);
    }
    bool suspended;
    {
        auto scope = handle_.mark();
        const auto attempts = compiler::concurrentWeakSweep() ? compiler::concurrentMarkMaxIterations() : 0;
        auto result = Kotlin_rust_gc_markConcurrent(head, weakRef, attempts, &handle_, [](GCHandle* handle) {
            stopTheWorld(*handle, "GC stop the world: finish marking");
        });
        RuntimeAssert(result.closed, "Pending mark work after suspended drain");
        scope.addObjects(result.marked);
        suspended = result.suspended;
    }
    gc::processWeaks<DefaultProcessWeaksTraits>(handle_, mm::ExternalRCRefRegistry::instance());
    if (!suspended) {
        stopTheWorld(handle_, "GC stop the world: prepare to sweep");
    }
    Kotlin_rust_gc_endMark();
#else
    gc::collectRootSetGlobals<GlobalRootTraits>(handle_, head);
    {
        auto scope = handle_.mark();
        scope.addObjects(Kotlin_rust_gc_drain(head, weakRef));
    }
    gc::processWeaks<DefaultProcessWeaksTraits>(handle_, mm::ExternalRCRefRegistry::instance());
#endif
}

gc::GC::GC(alloc::Allocator& allocator, gcScheduler::GCScheduler& scheduler) noexcept :
    impl_(std::make_unique<Impl>(allocator, scheduler)) {}

gc::GC::~GC() {
    impl_->state_.shutdown();
}

void gc::GC::ClearForTests() noexcept {
    GCHandle::ClearForTests();
}

int64_t gc::GC::Schedule() noexcept {
    return impl_->state_.schedule();
}

void gc::GC::WaitFinished(int64_t epoch) noexcept {
    impl_->state_.waitEpochFinished(epoch);
}

void gc::GC::WaitFinalizers(int64_t epoch) noexcept {
    impl_->state_.waitEpochFinalized(epoch);
}

void gc::GC::onEpochFinalized(int64_t epoch) noexcept {
    GCHandle::getByEpoch(epoch).finalizersDone();
    impl_->state_.finalized(epoch);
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

#ifdef KONAN_RUST_CMS
gc::barriers::ExternalRCRefReleaseGuard::Impl::Impl(mm::DirectRefAccessor ref) noexcept {
    if (mm::ThreadRegistry::IsCurrentThreadRegistered()) {
        state_ = ThreadStateGuard{ThreadState::kRunnable, true};
        Kotlin_rust_gc_beforeStore(ref.location());
    } else {
        // TLS destructors and other unattached threads cannot participate in
        // safepoints. Exclude the last decrement during the root scan only.
        externalRoots_ = mm::GlobalData::Instance().gc().impl().mark_.guardExternalRelease();
    }
}

ALWAYS_INLINE bool gc::barriers::ExternalRCRefReleaseGuard::isNoop() {
    return false;
}
PERFORMANCE_INLINE gc::barriers::ExternalRCRefReleaseGuard::ExternalRCRefReleaseGuard(mm::DirectRefAccessor ref) noexcept : impl_(ref) {}
#else
ALWAYS_INLINE bool gc::barriers::ExternalRCRefReleaseGuard::isNoop() {
    return true;
}
ALWAYS_INLINE gc::barriers::ExternalRCRefReleaseGuard::ExternalRCRefReleaseGuard(mm::DirectRefAccessor) noexcept {}
#endif
ALWAYS_INLINE gc::barriers::ExternalRCRefReleaseGuard::ExternalRCRefReleaseGuard(ExternalRCRefReleaseGuard&&) noexcept = default;
ALWAYS_INLINE gc::barriers::ExternalRCRefReleaseGuard::~ExternalRCRefReleaseGuard() noexcept = default;
ALWAYS_INLINE gc::barriers::ExternalRCRefReleaseGuard& gc::barriers::ExternalRCRefReleaseGuard::operator=(
        ExternalRCRefReleaseGuard&&) noexcept = default;
