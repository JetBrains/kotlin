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
// Rust owns the layout following ThreadData and supplies the backing storage.
struct mm::ThreadSeed {
    uintptr_t id;
    alloc::Allocator::ThreadData::Mutator* mutator;
    mm::GlobalsRegistry::Pending* globals;
    mm::ExternalRCRefRegistry::Chain* localRefs;
    void* tls;
    void* frame;
    void* standalone;
};
static_assert(sizeof(mm::ThreadSeed) == 7 * sizeof(void*) && offsetof(mm::ThreadSeed, standalone) == 6 * sizeof(void*));
static_assert(std::is_standard_layout_v<mm::ShadowStack> && std::is_trivially_destructible_v<mm::ShadowStack>);
static_assert(sizeof(mm::ShadowStack) == sizeof(void*) && alignof(mm::ShadowStack) == alignof(void*));
static_assert(std::is_standard_layout_v<mm::ThreadLocalStorageView>);
static_assert(sizeof(mm::ThreadLocalStorageView) == 64 && alignof(mm::ThreadLocalStorageView) == 8);
static_assert(alignof(mm::ThreadData) == alignof(size_t));
static_assert(std::is_trivially_destructible_v<mm::GlobalsRegistry::ThreadQueue>);
static_assert(std::is_trivially_destructible_v<mm::ThreadLocalStorageView>);
static_assert(std::is_trivially_destructible_v<mm::ExternalRCRefRegistry::Producer>);
static_assert(std::is_trivially_destructible_v<alloc::Allocator::ThreadData>);
static_assert(std::is_trivially_destructible_v<gcScheduler::GCScheduler::ThreadData>);
static_assert(std::is_trivially_destructible_v<gc::GC::ThreadData>);

extern "C" const size_t Kotlin_Rust_threadSize = sizeof(mm::ThreadData);
extern "C" void Kotlin_Rust_prepareStandalone(mm::ThreadSeed* seed) noexcept;
extern "C" void Kotlin_Rust_disposeStandalone(void* standalone) noexcept;
extern "C" void Kotlin_Rust_unregisterThread(mm::ThreadRegistry::Node* node) noexcept;
extern "C" void Kotlin_Rust_lockThreads() noexcept;
extern "C" void Kotlin_Rust_unlockThreads() noexcept;
extern "C" size_t Kotlin_Rust_threadCount() noexcept;
extern "C" mm::ThreadData* Kotlin_Rust_threadAt(size_t index) noexcept;

extern "C" const std::atomic<ThreadState>* Kotlin_Rust_standaloneThreadState() noexcept {
    if (!mm::ThreadRegistry::IsCurrentThreadRegistered()) return nullptr;
    return mm::ThreadRegistry::Instance().CurrentThreadData()->suspensionData().stateAddress();
}

namespace {

mm::ThreadSeed standaloneSeed(uintptr_t id) noexcept {
    mm::ThreadSeed seed;
    Kotlin_Rust_prepareStandalone(&seed);
    seed.id = id;
    return seed;
}

} // namespace

mm::ThreadData::ThreadData(uintptr_t id) noexcept : ThreadData(standaloneSeed(id)) {}

mm::ThreadData::ThreadData(const ThreadSeed& seed) noexcept :
    threadId_(seed.id), globalsThreadQueue_(seed.globals), tls_(*::new (seed.tls) ThreadLocalStorageView()),
    externalRCRefRegistry_(ExternalRCRefRegistry::instance(), seed.localRefs), shadowStack_(*::new (seed.frame) ShadowStack()),
    allocator_(seed.mutator), standalone_(seed.standalone), suspensionData_(ThreadState::kNative, *this) {}

mm::ThreadData::~ThreadData() {
    if (standalone_) Kotlin_Rust_disposeStandalone(standalone_);
}

// Only the C++ views and suspension atomic need placement construction.
// Rust owns registration, thread binding and storage on both sides of this call.
extern "C" const std::atomic<ThreadState>* Kotlin_Rust_constructThread(void* storage, const mm::ThreadSeed* seed) noexcept {
    auto* thread = ::new (storage) mm::ThreadData(*seed);
    return thread->suspensionData().stateAddress();
}

extern "C" void Kotlin_Rust_destroyThread(mm::ThreadData* thread) noexcept {
    std::destroy_at(thread);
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
    return reinterpret_cast<Node*>(InitMemory());
#else
    auto lock = list_.LockForIter();
    auto* threadDataNode = list_.Emplace(konan::currentThreadId());
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
    Node*& currentDataNode = currentThreadDataNode_;
    RuntimeAssert(!IsCurrentThreadRegistered(), "This thread already had some data assigned to it.");
    currentDataNode = threadDataNode;
    threadDataNode->Get()->gc().onThreadRegistration();
    return threadDataNode;
#endif
}

void mm::ThreadRegistry::Unregister(Node* threadDataNode) noexcept {
#ifdef KONAN_RUST_RUNTIME
    Kotlin_Rust_unregisterThread(threadDataNode);
#else
    AssertThreadState(threadDataNode->Get(), ThreadState::kNative);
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
