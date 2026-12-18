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

// All pointers in the seed refer to the same pinned Rust allocation.
// Rust owns the layout of its prefix and passes only opaque handles.
struct mm::ThreadSeed {
    uintptr_t id;
    alloc::Allocator::ThreadData::Mutator* mutator;
    mm::GlobalsRegistry::Pending* globals;
    mm::ExternalRCRefRegistry::Chain* localRefs;
    void* standalone;
};
static_assert(sizeof(mm::ThreadSeed) == 5 * sizeof(void*) && offsetof(mm::ThreadSeed, standalone) == 4 * sizeof(void*));
static_assert(alignof(mm::ThreadData) <= alignof(size_t));
static_assert(std::is_trivially_destructible_v<mm::GlobalsRegistry::ThreadQueue>);
static_assert(std::is_trivially_destructible_v<mm::ThreadLocalStorageView>);
static_assert(std::is_trivially_destructible_v<mm::ExternalRCRefRegistry::Producer>);
static_assert(std::is_trivially_destructible_v<alloc::Allocator::ThreadData>);
static_assert(std::is_trivially_destructible_v<gcScheduler::GCScheduler::ThreadData>);
static_assert(std::is_trivially_destructible_v<gc::GC::ThreadData>);

extern "C" void* Kotlin_Rust_prepareThread(
        size_t nodeSize, void* heap, const std::atomic<mm::GlobalsRegistry::Block*>* globals, mm::ThreadSeed* seed) noexcept;
extern "C" void Kotlin_Rust_disposeStandalone(
        void* standalone, const mm::ExternalRCRefRegistry::Chain* published, mm::ThreadLocalStorageView::Storage* tls) noexcept;
extern "C" void Kotlin_Rust_registerThread(
        void* thread, const std::atomic<ThreadState>* state, FrameOverlay* const* frame, mm::ThreadLocalStorageView::Storage* tls) noexcept;
extern "C" void Kotlin_Rust_unregisterThread(
        mm::ThreadRegistry::Node* node, const mm::ExternalRCRefRegistry::Chain* published) noexcept;
extern "C" void Kotlin_Rust_reclaimThread(void* storage) noexcept;
extern "C" void Kotlin_Rust_lockThreads() noexcept;
extern "C" void Kotlin_Rust_unlockThreads() noexcept;
extern "C" size_t Kotlin_Rust_threadCount() noexcept;
extern "C" mm::ThreadData* Kotlin_Rust_threadAt(size_t index) noexcept;

extern "C" const std::atomic<ThreadState>* Kotlin_Rust_standaloneThreadState() noexcept {
    if (!mm::ThreadRegistry::IsCurrentThreadRegistered()) return nullptr;
    return mm::ThreadRegistry::Instance().CurrentThreadData()->suspensionData().stateAddress();
}

namespace {

void* prepareThread(size_t bytes, mm::ThreadSeed& seed) noexcept {
    auto& global = mm::GlobalData::Instance();
    return Kotlin_Rust_prepareThread(bytes, global.allocator().rustHeap().heap, global.globalsRegistry().publishedBlocks(), &seed);
}

mm::ThreadSeed standaloneSeed(uintptr_t id) noexcept {
    mm::ThreadSeed seed;
    prepareThread(0, seed);
    seed.id = id;
    return seed;
}

} // namespace

mm::ThreadData::ThreadData(uintptr_t id) noexcept : ThreadData(standaloneSeed(id)) {}

mm::ThreadData::ThreadData(const ThreadSeed& seed) noexcept :
    threadId_(seed.id), globalsThreadQueue_(seed.globals),
    externalRCRefRegistry_(ExternalRCRefRegistry::instance(), seed.localRefs),
    allocator_(seed.mutator), standalone_(seed.standalone), suspensionData_(ThreadState::kNative, *this) {}

mm::ThreadData::~ThreadData() {
    if (standalone_) Kotlin_Rust_disposeStandalone(standalone_, externalRCRefRegistry_.globalChain(), tls_.storage());
}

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
    ThreadSeed seed;
    auto* storage = prepareThread(sizeof(ThreadData), seed);
    // Start the C++ views, shadow stack and suspension atomic in the
    // allocation supplied by Rust before publishing the descriptor.
    auto* threadDataNode = ::new (storage) ThreadData(seed);
    Kotlin_Rust_registerThread(
            storage, threadDataNode->suspensionData().stateAddress(), threadDataNode->shadowStack().currentFrameAddress(),
            threadDataNode->tls().storage());
#else
    auto lock = list_.LockForIter();
    auto* threadDataNode = list_.Emplace(konan::currentThreadId());
#endif
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
    Node*& currentDataNode = currentThreadDataNode_;
    RuntimeAssert(!IsCurrentThreadRegistered(), "This thread already had some data assigned to it.");
    currentDataNode = threadDataNode;
#ifndef KONAN_RUST_RUNTIME
    threadDataNode->Get()->gc().onThreadRegistration();
#endif
    return threadDataNode;
}

void mm::ThreadRegistry::Unregister(Node* threadDataNode) noexcept {
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
#ifdef KONAN_RUST_RUNTIME
    Kotlin_Rust_unregisterThread(threadDataNode, threadDataNode->externalRCRefRegistry().globalChain());
    // The Rust handoff is complete. End the views' lifetimes outside the lock.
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
