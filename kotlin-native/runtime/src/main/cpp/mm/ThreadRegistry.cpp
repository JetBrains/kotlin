/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadRegistry.hpp"

#include "mm/GlobalData.hpp"
#include "Porting.h"
#include "mm/ThreadData.hpp"
#include "mm/ThreadState.hpp"

using namespace kotlin;

#ifdef KONAN_RUST_RUNTIME
namespace {

// Nested readers (including tests that inspect a suspended registry) can
// share the same borrow. Attach and detach never need to read this TLS.
thread_local unsigned registryBorrows = 0;

} // namespace

// Mirrored by gc/roots/threads.rs. Register pinned addresses once. The
// collector only borrows their contents while the mutator is suspended.
struct RustThread {
    mm::ThreadData* thread;
    const std::atomic<ThreadState>* state;
    FrameOverlay* const* frame;
    mm::ThreadLocalStorage::Storage* tls;
    void* attachment;
    mm::ExternalRCRefRegistry::Chain* localRefs;
    mm::GlobalsRegistry::Pending* globals;
};
static_assert(sizeof(RustThread) == 7 * sizeof(void*));

struct RustThreadSeed {
    alloc::Allocator::ThreadData::Mutator* mutator;
    uintptr_t id;
};
static_assert(sizeof(RustThreadSeed) == 2 * sizeof(void*));
// The pinned node follows the Rust allocation cache, dense table index and thread ID.
static_assert(alignof(mm::ThreadRegistry::Node) <= alignof(size_t));

extern "C" void* Kotlin_Rust_prepareThread(size_t nodeSize, void* heap, RustThreadSeed* seed) noexcept;
extern "C" void Kotlin_Rust_registerThread(mm::ThreadRegistry::Node* node, const RustThread* descriptor) noexcept;
extern "C" void Kotlin_Rust_unregisterThread(
        mm::ThreadRegistry::Node* node, const mm::ExternalRCRefRegistry::Chain* published) noexcept;
extern "C" void Kotlin_Rust_reclaimThread(void* storage) noexcept;
extern "C" void Kotlin_Rust_lockThreads() noexcept;
extern "C" void Kotlin_Rust_unlockThreads() noexcept;
extern "C" size_t Kotlin_Rust_threadCount() noexcept;
extern "C" mm::ThreadData* Kotlin_Rust_threadAt(size_t index) noexcept;

void mm::ThreadRegistry::Mutex::lock() noexcept {
    if (registryBorrows++ == 0) Kotlin_Rust_lockThreads();
}

void mm::ThreadRegistry::Mutex::unlock() noexcept {
    if (--registryBorrows == 0) Kotlin_Rust_unlockThreads();
}

mm::ThreadData& mm::ThreadRegistry::Iterator::operator*() const noexcept {
    return *Kotlin_Rust_threadAt(index_);
}

mm::ThreadRegistry::Iterator mm::ThreadRegistry::Iterable::end() const noexcept {
    return Iterator(Kotlin_Rust_threadCount());
}
#endif

// static
mm::ThreadRegistry& mm::ThreadRegistry::Instance() noexcept {
    return mm::GlobalData::Instance().threadRegistry();
}

mm::ThreadRegistry::Node* mm::ThreadRegistry::RegisterCurrentThread() noexcept {
#ifdef KONAN_RUST_RUNTIME
    auto* heap = mm::GlobalData::Instance().allocator().rustHeap().heap;
    RustThreadSeed seed;
    auto* storage = Kotlin_Rust_prepareThread(sizeof(Node), heap, &seed);
    // Shared modules (including the aggressive scheduler) require a real
    // C++ Node and ThreadData. Start their lifetimes before publication.
    auto* threadDataNode = ::new (storage) Node(std::allocator<ThreadData>{}, seed.id, seed.mutator);
    auto* thread = threadDataNode->Get();
    RustThread descriptor{
            thread, thread->suspensionData().stateAddress(), thread->shadowStack().currentFrameAddress(), thread->tls().storage(),
            nullptr, thread->externalRCRefRegistry().localChain(), thread->globalsThreadQueue().pending()};
    Kotlin_Rust_registerThread(threadDataNode, &descriptor);
#else
    auto lock = list_.LockForIter();
    auto* threadDataNode = list_.Emplace(konan::currentThreadId());
#endif
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
    Node*& currentDataNode = currentThreadDataNode_;
    RuntimeAssert(!IsCurrentThreadRegistered(), "This thread already had some data assigned to it.");
    currentDataNode = threadDataNode;
    threadDataNode->Get()->gc().onThreadRegistration();
    return threadDataNode;
}

void mm::ThreadRegistry::Unregister(Node* threadDataNode) noexcept {
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
#ifdef KONAN_RUST_RUNTIME
    auto* thread = threadDataNode->Get();
    Kotlin_Rust_unregisterThread(threadDataNode, thread->externalRCRefRegistry().globalChain());
    // Rust has handed off the embedded cache and emptied both queues. The
    // remaining C++ destructors can run outside the registry critical section.
    thread->allocator().detachMutator();
    std::destroy_at(threadDataNode);
    Kotlin_Rust_reclaimThread(threadDataNode);
#else
    list_.Erase(threadDataNode);
#endif
    // Do not touch `currentThreadData_` as TLS may already have been deallocated.
}

mm::ThreadRegistry::Iterable mm::ThreadRegistry::LockForIter() noexcept {
#ifdef KONAN_RUST_RUNTIME
    return Iterable(storage_.mutex);
#else
    return list_.LockForIter();
#endif
}

std::unique_lock<mm::ThreadRegistry::Mutex> mm::ThreadRegistry::Lock() noexcept {
#ifdef KONAN_RUST_RUNTIME
    return std::unique_lock(storage_.mutex);
#else
    return list_.Lock();
#endif
}

void mm::ThreadRegistry::waitAllThreadsImpl(void* context, bool (*predicate)(void*, ThreadData&) noexcept) noexcept {
    auto iter = LockForIter();
    auto check = [=](ThreadData& thread) noexcept { return predicate(context, thread); };
    while (!std::all_of(iter.begin(), iter.end(), check)) {
        std::this_thread::yield();
    }
}

PERFORMANCE_INLINE mm::ThreadData* mm::ThreadRegistry::CurrentThreadData() const noexcept {
    return CurrentThreadDataNode()->Get();
}

void mm::ThreadRegistry::PublishAll() noexcept {
    for (auto& thread : LockForIter()) {
        thread.Publish();
    }
}

mm::ThreadRegistry::ThreadRegistry() = default;
mm::ThreadRegistry::~ThreadRegistry() = default;

// static
THREAD_LOCAL_VARIABLE mm::ThreadRegistry::Node* mm::ThreadRegistry::currentThreadDataNode_ = nullptr;
