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
// Mirrored by gc/roots/threads.rs. Register pinned addresses once. The
// collector only borrows their contents while the mutator is suspended.
struct RustThread {
    mm::ThreadData* thread;
    const std::atomic<ThreadState>* state;
    FrameOverlay* const* frame;
    const mm::ThreadLocalStorage::Roots* tls;
    void* mutator;
    mm::ExternalRCRefRegistry::Chain* localRefs;
    const mm::ExternalRCRefRegistry::Chain* globalRefs;
    mm::GlobalsRegistry::Pending* globals;
};
static_assert(sizeof(RustThread) == 8 * sizeof(void*));
static_assert(sizeof(mm::ThreadLocalStorage::Roots) == 2 * sizeof(void*));

extern "C" void* Kotlin_RustHeap_GetMutator(alloc::Allocator::ThreadData* data) noexcept;
extern "C" void Kotlin_Rust_registerThread(const RustThread* thread) noexcept;
extern "C" void Kotlin_Rust_unregisterThread(
        mm::ThreadData* thread, mm::ThreadRegistry* registry, mm::ThreadRegistry::Node* node,
        void (*erase)(mm::ThreadRegistry*, mm::ThreadRegistry::Node*) noexcept) noexcept;
#endif

// static
mm::ThreadRegistry& mm::ThreadRegistry::Instance() noexcept {
    return mm::GlobalData::Instance().threadRegistry();
}

mm::ThreadRegistry::Node* mm::ThreadRegistry::RegisterCurrentThread() noexcept {
    auto lock = list_.LockForIter();
    auto* threadDataNode = list_.Emplace(konan::currentThreadId());
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
    Node*& currentDataNode = currentThreadDataNode_;
    RuntimeAssert(!IsCurrentThreadRegistered(), "This thread already had some data assigned to it.");
    currentDataNode = threadDataNode;
    threadDataNode->Get()->gc().onThreadRegistration();
#ifdef KONAN_RUST_RUNTIME
    auto* thread = threadDataNode->Get();
    RustThread descriptor{
            thread, thread->suspensionData().stateAddress(), thread->shadowStack().currentFrameAddress(), thread->tls().roots(),
            Kotlin_RustHeap_GetMutator(&thread->allocator()), thread->externalRCRefRegistry().localChain(),
            thread->externalRCRefRegistry().globalChain(), thread->globalsThreadQueue().pending()};
    Kotlin_Rust_registerThread(&descriptor);
#endif
    return threadDataNode;
}

void mm::ThreadRegistry::Unregister(Node* threadDataNode) noexcept {
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
#ifdef KONAN_RUST_RUNTIME
    // Lock order is always the shared registry, then the Rust registry.
    // Erase takes this recursive mutex again. Destruction hands off unused
    // allocation pages and must finish before the collector resets caches.
    auto lock = list_.Lock();
    Kotlin_Rust_unregisterThread(threadDataNode->Get(), this, threadDataNode, [](ThreadRegistry* registry, Node* node) noexcept {
        registry->list_.Erase(node);
    });
#else
    list_.Erase(threadDataNode);
#endif
    // Do not touch `currentThreadData_` as TLS may already have been deallocated.
}

mm::ThreadRegistry::Iterable mm::ThreadRegistry::LockForIter() noexcept {
    return list_.LockForIter();
}

std::unique_lock<mm::ThreadRegistry::Mutex> mm::ThreadRegistry::Lock() noexcept {
    return list_.Lock();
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
