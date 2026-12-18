/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "alloc/Allocator.hpp"

#include "AllocationSize.hpp"
#include "CustomFinalizerProcessor.hpp"
#include "alloc/HeapObject.hpp"
#include "alloc/SegregatedFinalizerProcessor.hpp"
#include "mm/GlobalData.hpp"
#include "mm/ThreadState.hpp"

using namespace kotlin;

namespace {

using Object = alloc::HeapObject<gc::GC::ObjectData>;
using Array = alloc::HeapArray<gc::GC::ObjectData>;
using Extra = mm::ExtraObjectData;
using ExtraCell = alloc::ExtraObjectCell;

// Opaque handles to the allocator in rust/heap.rs. The C++ side constructs
// Kotlin objects, owns the runtime callbacks and maintains finalizer queues.
struct Heap;
struct Mutator;
struct KeptStats {
    uint64_t count;
    size_t bytes;
    uint64_t blackAllocations;
};
using Visit = void(void*, uint8_t*) noexcept;
using Retain = bool(void*, uint8_t*, bool) noexcept;

extern "C" Heap* Kotlin_RustHeap_Create(void (*notify)(size_t) noexcept) noexcept;
extern "C" void Kotlin_RustHeap_Destroy(Heap*) noexcept;
extern "C" void Kotlin_RustHeap_Clear(Heap*) noexcept;
extern "C" size_t Kotlin_RustHeap_ReservedBytes(const Heap*) noexcept;
extern "C" Mutator* Kotlin_RustHeap_CreateMutator(Heap*) noexcept;
extern "C" void Kotlin_RustHeap_DestroyMutator(Mutator*) noexcept;
extern "C" void Kotlin_RustHeap_ResetMutator(Mutator*) noexcept;
extern "C" uint8_t* Kotlin_RustHeap_Allocate(Mutator*, size_t bytes, bool extra) noexcept;
extern "C" void Kotlin_RustHeap_Visit(const Heap*, bool extra, void* context, Visit* visit) noexcept;
extern "C" void Kotlin_RustHeap_Prepare(Heap*) noexcept;
extern "C" void Kotlin_RustHeap_Sweep(Heap*, bool extra, void* context, Retain* retain, KeptStats* batch) noexcept;

static_assert(kObjectAlignment == sizeof(void*) && sizeof(void*) == 8);
static_assert(alignof(ExtraCell) <= kObjectAlignment && sizeof(ExtraCell) <= 2048);

struct Sweep {
    gc::GCHandle::GCSweepScope stats;
    alloc::FinalizerQueue& queue;

    // Extra data owns any Objective-C release and weak reference. Only
    // Kotlin finalizers (cleaners and weak reference implementations) also
    // need the object's body, which must survive until the callback finishes.
    bool retainForFinalization(ObjHeader* object) noexcept {
        auto* extra = Extra::Get(object);
        if (!extra) return false;

        if (!extra->getFlag(Extra::FLAGS_IN_FINALIZER_QUEUE)) {
            extra->setFlag(Extra::FLAGS_IN_FINALIZER_QUEUE);
            extra->ClearRegularWeakReferenceImpl();
            bool main = compiler::objcDisposeOnMain() && extra->getFlag(Extra::FLAGS_RELEASE_ON_MAIN_QUEUE);
            (main ? queue.mainThread : queue.regular).PushNonAtomic(ExtraCell::fromExtraObject(extra));
            if (HasFinalizersDataInObject(object)) return true;
            extra->UnlinkFromBaseObject();
            return false;
        }
        // The previous epoch's finalizer may still be using this object.
        // Its final access publishes FLAGS_FINALIZED through the atomic flags.
        if (!extra->getFlag(Extra::FLAGS_FINALIZED)) return true;
        extra->UnlinkFromBaseObject();
        extra->setFlag(Extra::FLAGS_SWEEPABLE);
        return false;
    }

    static bool retain(void* context, uint8_t* slot, bool marked) noexcept {
        auto& self = *static_cast<Sweep*>(context);
        auto* obj = reinterpret_cast<Object*>(slot);
        if (!marked) {
            if (!self.retainForFinalization(obj->object())) {
                self.stats.addSweptObject();
                return false;
            }
            self.stats.addMarkedObject();
        }
        self.stats.addKeptObject(obj->size());
        return true;
    }
};

bool retainExtra(void* context, uint8_t* slot, bool) noexcept {
    auto& stats = *static_cast<gc::GCHandle::GCSweepExtraObjectsScope*>(context);
    auto* extra = reinterpret_cast<ExtraCell*>(slot)->Data();
    if (extra->getFlag(Extra::FLAGS_SWEEPABLE)) {
        extra->~Extra();
        stats.addSweptObject();
        return false;
    }
    stats.addKeptObject(sizeof(Extra));
    return true;
}

} // namespace

class alloc::Allocator::Impl : private Pinned {
public:
    Impl() noexcept {
        RuntimeCheck(Object::descriptorFrom(nullptr).fieldOffset<1>() == sizeof(void*), "Rust heap expects one GC header word");
    }

    // Keep storage alive until the finalizer processor has joined its thread.
    const std::unique_ptr<Heap, decltype(&Kotlin_RustHeap_Destroy)> heap{
            Kotlin_RustHeap_Create(OnMemoryAllocation), Kotlin_RustHeap_Destroy};
    FinalizerQueue pending;
    SegregatedFinalizerProcessor<FinalizerQueueSingle, FinalizerQueueTraits> finalizers{
            [](int64_t epoch) noexcept { mm::GlobalData::Instance().gc().onEpochFinalized(epoch); }};
};

class alloc::Allocator::ThreadData::Impl : private Pinned {
public:
    explicit Impl(Heap* heap) noexcept : mutator(Kotlin_RustHeap_CreateMutator(heap)) {}
    ~Impl() { Kotlin_RustHeap_DestroyMutator(mutator); }

    Mutator* const mutator;
};

alloc::Allocator::ThreadData::ThreadData(Allocator& allocator) noexcept : impl_(std::make_unique<Impl>(allocator.impl().heap.get())) {}

alloc::Allocator::ThreadData::~ThreadData() = default;

PERFORMANCE_INLINE ObjHeader* alloc::Allocator::ThreadData::allocateObject(const TypeInfo* typeInfo) noexcept {
    auto descriptor = Object::descriptorFrom(typeInfo);
    auto* heapObject = descriptor.construct(Kotlin_RustHeap_Allocate(impl_->mutator, descriptor.size(), false));
    auto* object = heapObject->object();
    if (typeInfo->flags_ & TF_HAS_FINALIZER) {
        auto& extra = allocateExtraObjectData(object, typeInfo);
        object->typeInfoOrMeta_ = reinterpret_cast<TypeInfo*>(&extra);
    } else {
        object->typeInfoOrMeta_ = const_cast<TypeInfo*>(typeInfo);
    }
    return object;
}

PERFORMANCE_INLINE ArrayHeader* alloc::Allocator::ThreadData::allocateArray(const TypeInfo* typeInfo, uint32_t elements) noexcept {
    auto descriptor = Array::descriptorFrom(typeInfo, elements);
    auto* heapArray = descriptor.construct(Kotlin_RustHeap_Allocate(impl_->mutator, descriptor.size(), false));
    auto* array = heapArray->array();
    array->typeInfoOrMeta_ = const_cast<TypeInfo*>(typeInfo);
    array->count_ = elements;
    return array;
}

mm::ExtraObjectData& alloc::Allocator::ThreadData::allocateExtraObjectData(ObjHeader* object, const TypeInfo* typeInfo) noexcept {
    auto* cell = new (Kotlin_RustHeap_Allocate(impl_->mutator, sizeof(ExtraCell), true)) ExtraCell;
    return *new (cell->data_) Extra(object, typeInfo);
}

void alloc::Allocator::ThreadData::destroyUnattachedExtraObjectData(mm::ExtraObjectData& extraObject) noexcept {
    extraObject.setFlag(Extra::FLAGS_SWEEPABLE);
}

void alloc::Allocator::ThreadData::prepareForGC() noexcept {
    Kotlin_RustHeap_ResetMutator(impl_->mutator);
}

void alloc::Allocator::ThreadData::clearForTests() noexcept {
    prepareForGC();
}

alloc::Allocator::Allocator() noexcept : impl_(std::make_unique<Impl>()) {}

alloc::Allocator::~Allocator() = default;

void alloc::Allocator::prepareForGC() noexcept {
    // Mutator caches are empty and marking is complete. Future allocations
    // belong to the next collection, even when sweep runs after resumption.
    Kotlin_RustHeap_Prepare(impl_->heap.get());
}

void alloc::Allocator::clearForTests() noexcept {
    stopFinalizerThreadIfRunning();
    impl_->pending = {};
    Kotlin_RustHeap_Clear(impl_->heap.get());
}

void alloc::Allocator::TraverseAllocatedObjects(std::function<void(ObjHeader*)> fn) noexcept {
    Kotlin_RustHeap_Visit(impl_->heap.get(), false, &fn, [](void* context, uint8_t* slot) noexcept {
        (*static_cast<decltype(fn)*>(context))(reinterpret_cast<Object*>(slot)->object());
    });
}

void alloc::Allocator::TraverseAllocatedExtraObjects(std::function<void(mm::ExtraObjectData*)> fn) noexcept {
    Kotlin_RustHeap_Visit(impl_->heap.get(), true, &fn, [](void* context, uint8_t* slot) noexcept {
        (*static_cast<decltype(fn)*>(context))(reinterpret_cast<ExtraCell*>(slot)->Data());
    });
}

void alloc::Allocator::startFinalizerThreadIfNeeded() noexcept {
    NativeOrUnregisteredThreadGuard guard(true);
    impl_->finalizers.startThreadIfNeeded();
}

void alloc::Allocator::stopFinalizerThreadIfRunning() noexcept {
    NativeOrUnregisteredThreadGuard guard(true);
    impl_->finalizers.stopThread();
}

bool alloc::Allocator::finalizersThreadIsRunning() noexcept {
    return impl_->finalizers.isThreadRunning();
}

void alloc::Allocator::configureMainThreadFinalizerProcessor(std::function<void(alloc::RunLoopFinalizerProcessorConfig&)> f) noexcept {
    impl_->finalizers.configureMainThread(std::move(f));
}

bool alloc::Allocator::mainThreadFinalizerProcessorAvailable() noexcept {
    return impl_->finalizers.mainThreadAvailable();
}

void alloc::Allocator::sweep(gc::GCHandle gcHandle) noexcept {
    RuntimeAssert(impl_->pending.size() == 0, "Previous finalizers were not scheduled");
    {
        Sweep sweep{gcHandle.sweep(), impl_->pending};
        KeptStats kept{};
        Kotlin_RustHeap_Sweep(impl_->heap.get(), false, &sweep, Sweep::retain, &kept);
        sweep.stats.addKeptObjects(kept.count, kept.bytes);
        sweep.stats.addMarkedObjects(kept.blackAllocations);
    }
    // Sweep extra cells last. Ordinary objects can still refer to these
    // cells while being swept. Only detached, sweepable cells may be reused.
    auto stats = gcHandle.sweepExtraObjects();
    Kotlin_RustHeap_Sweep(impl_->heap.get(), true, &stats, retainExtra, nullptr);
}

void alloc::Allocator::scheduleFinalization(gc::GCHandle gcHandle) noexcept {
    gcHandle.finalizersScheduled(impl_->pending.size());
    impl_->finalizers.schedule(std::move(impl_->pending), gcHandle.getEpoch());
}

void alloc::initObjectPool() noexcept {}

void alloc::compactObjectPoolInCurrentThread() noexcept {}

gc::GC::ObjectData& alloc::objectDataForObject(ObjHeader* object) noexcept {
    return Object::from(object).heapHeader();
}

ObjHeader* alloc::objectForObjectData(gc::GC::ObjectData& objectData) noexcept {
    return Object::from(objectData).object();
}

size_t alloc::allocatedHeapSize(ObjHeader* object) noexcept {
    return Object::from(object).size();
}

size_t alloc::allocatedBytes() noexcept {
    return Kotlin_RustHeap_ReservedBytes(mm::GlobalData::Instance().allocator().impl().heap.get());
}

void alloc::destroyExtraObjectData(mm::ExtraObjectData& extraObject) noexcept {
    extraObject.ReleaseAssociatedObject();
    extraObject.setFlag(extraObject.GetBaseObject() ? Extra::FLAGS_FINALIZED : Extra::FLAGS_SWEEPABLE);
}
