/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#ifndef RUNTIME_MM_THREAD_DATA_H
#define RUNTIME_MM_THREAD_DATA_H

#include <atomic>
#include <cstdint>
#include <vector>

#include "mm/GlobalData.hpp"
#include "mm/GlobalsRegistry.hpp"
#include "gc/GC.hpp"
#include "mm/ShadowStack.hpp"
#include "mm/ExternalRCRefRegistry.hpp"
#include "mm/ThreadLocalStorage.hpp"
#include "Utils.hpp"
#include "mm/ThreadSuspension.hpp"

struct ObjHeader;

namespace kotlin {
namespace mm {

#ifdef KONAN_RUST_RUNTIME
struct ThreadSeed;
#endif

// `ThreadData` is supposed to be thread local singleton.
// Pin it in memory to prevent accidental copying.
class ThreadData final : private Pinned {
public:
#ifdef KONAN_RUST_RUNTIME
    explicit ThreadData(uintptr_t threadId) noexcept;
    explicit ThreadData(const ThreadSeed& seed) noexcept;
    ~ThreadData();

    // MemoryState is opaque to shared bitcode. The selected runtime uses
    // this object itself as the pinned node instead of a linked-list owner.
    ThreadData* Get() noexcept { return this; }
#else
    explicit ThreadData(uintptr_t threadId) noexcept :
        threadId_(threadId),
        globalsThreadQueue_(GlobalsRegistry::Instance()),
        externalRCRefRegistry_(ExternalRCRefRegistry::instance()),
        gcScheduler_(GlobalData::Instance().gcScheduler(), *this),
        allocator_(GlobalData::Instance().allocator()),
        gc_(GlobalData::Instance().gc(), *this),
        suspensionData_(ThreadState::kNative, *this) {}

    ~ThreadData() = default;
#endif

    uintptr_t threadId() const noexcept { return threadId_; }

    GlobalsRegistry::ThreadQueue& globalsThreadQueue() noexcept { return globalsThreadQueue_; }

    ThreadLocalStorageView& tls() noexcept { return tls_; }

    ExternalRCRefRegistry::Producer& externalRCRefRegistry() noexcept { return externalRCRefRegistry_; }

    ThreadState state() noexcept { return suspensionData_.state(); }

    ThreadState setState(ThreadState state) noexcept { return suspensionData_.setState(state); }

    ShadowStack& shadowStack() noexcept { return shadowStack_; }

#ifndef KONAN_RUST_RUNTIME
    std::vector<std::pair<ObjHeader**, ObjHeader*>>& initializingSingletons() noexcept { return initializingSingletons_; }
#endif

    gcScheduler::GCScheduler::ThreadData& gcScheduler() noexcept { return gcScheduler_; }

    alloc::Allocator::ThreadData& allocator() noexcept { return allocator_; }

    gc::GC::ThreadData& gc() noexcept { return gc_; }

    ThreadSuspensionData& suspensionData() { return suspensionData_; }

    void Publish() noexcept {
        // TODO: These use separate locks, which is inefficient.
        globalsThreadQueue_.Publish();
        externalRCRefRegistry_.publish();
    }

    void ClearForTests() noexcept {
        globalsThreadQueue_.ClearForTests();
        externalRCRefRegistry_.clearForTests();
        allocator_.clearForTests();
    }

private:
    const uintptr_t threadId_;
    GlobalsRegistry::ThreadQueue globalsThreadQueue_;
#ifdef KONAN_RUST_RUNTIME
    // Non-owning views into the pinned Rust attachment.
    ThreadLocalStorageView& tls_;
    ExternalRCRefRegistry::Producer externalRCRefRegistry_;
    ShadowStack& shadowStack_;
    [[no_unique_address]] gcScheduler::GCScheduler::ThreadData gcScheduler_;
    [[no_unique_address]] gc::GC::ThreadData gc_;
    alloc::Allocator::ThreadData allocator_;
    // For standalone instances only. Registered threads are released by
    // the registry after the constructor's matching placement destruction.
    void* standalone_;
#else
    ThreadLocalStorageView tls_;
    ExternalRCRefRegistry::Producer externalRCRefRegistry_;
    ShadowStack shadowStack_;
    gcScheduler::GCScheduler::ThreadData gcScheduler_;
    alloc::Allocator::ThreadData allocator_;
    gc::GC::ThreadData gc_;
    std::vector<std::pair<ObjHeader**, ObjHeader*>> initializingSingletons_;
#endif
    ThreadSuspensionData suspensionData_;
};

} // namespace mm
} // namespace kotlin

#endif // RUNTIME_MM_THREAD_DATA_H
