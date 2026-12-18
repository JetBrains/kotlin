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
    const mm::ThreadLocalStorage::Roots* tls;
    void* attachment;
    mm::ExternalRCRefRegistry::Chain* localRefs;
    mm::GlobalsRegistry::Pending* globals;
};
static_assert(sizeof(RustThread) == 7 * sizeof(void*));
static_assert(sizeof(mm::ThreadLocalStorage::Roots) == 2 * sizeof(void*));
// The pinned node follows the Rust allocation cache, dense table index and thread ID.
static_assert(alignof(mm::ThreadRegistry::Node) <= alignof(size_t));

extern "C" mm::ThreadRegistry::Node* Kotlin_Rust_registerThread(size_t nodeSize, uintptr_t threadId, void* heap) noexcept;
extern "C" void Kotlin_Rust_unregisterThread(mm::ThreadRegistry::Node* node) noexcept;
extern "C" void Kotlin_Rust_lockThreads() noexcept;
extern "C" void Kotlin_Rust_unlockThreads() noexcept;
extern "C" size_t Kotlin_Rust_threadCount() noexcept;
extern "C" mm::ThreadData* Kotlin_Rust_threadAt(size_t index) noexcept;

extern "C" void Kotlin_Rust_constructThread(
        void* storage, uintptr_t threadId, alloc::Allocator::ThreadData::Mutator* mutator, RustThread* descriptor) noexcept {
    auto* node = ::new (storage) mm::ThreadRegistry::Node(std::allocator<mm::ThreadData>{}, threadId, mutator);
    auto* thread = node->Get();
    *descriptor = {
            thread, thread->suspensionData().stateAddress(), thread->shadowStack().currentFrameAddress(), thread->tls().roots(),
            nullptr, thread->externalRCRefRegistry().localChain(), thread->globalsThreadQueue().pending()};
}

extern "C" void Kotlin_Rust_destroyThread(mm::ThreadRegistry::Node* node) noexcept {
    node->Get()->allocator().detachMutator();
    std::destroy_at(node);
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
    auto* heap = mm::GlobalData::Instance().allocator().rustHeap().heap;
    auto* threadDataNode = Kotlin_Rust_registerThread(sizeof(Node), konan::currentThreadId(), heap);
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
    Kotlin_Rust_unregisterThread(threadDataNode);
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
