/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#ifndef RUNTIME_MM_GLOBALS_REGISTRY_H
#define RUNTIME_MM_GLOBALS_REGISTRY_H

#include <cstddef>

#include "Memory.h"
#include "MultiSourceQueue.hpp"
#include "mm/ThreadRegistry.hpp"
#include "Utils.hpp"

namespace kotlin {
namespace mm {

class GlobalsRegistry : Pinned {
    using Mutex = SpinLock;

public:
#ifdef KONAN_RUST_RUNTIME
    // Keep the surrounding GlobalData and ThreadData layouts compatible
    // with runtime modules shared by the two implementations.
    using LegacyQueue = MultiSourceQueue<ObjHeader**, Mutex>;

    // Rust owns these append-only blocks. A memory dump can walk the same
    // immutable snapshot as the marker, without acquiring a list lock.
    struct Block {
        Block* next;
        size_t count;
        ObjHeader** slots[64];
    };
    static_assert(sizeof(Block) == 66 * sizeof(void*) && offsetof(Block, slots) == 2 * sizeof(void*));

    struct Pending {
        std::atomic<Block*>* published;
        Block* first;
        Block* last;
    };
    static_assert(sizeof(Pending) == 3 * sizeof(void*) && std::atomic<Block*>::is_always_lock_free);

    class ThreadQueue : private Pinned {
    public:
        explicit ThreadQueue(GlobalsRegistry& registry) noexcept : pending_{&registry.head_, nullptr, nullptr} {}
        ~ThreadQueue() { Publish(); }

        void Insert(ObjHeader** location) noexcept;
        void Publish() noexcept;
        void ClearForTests() noexcept;
        Pending* pending() noexcept { return &pending_; }

    private:
        Pending pending_;
        [[maybe_unused]] std::byte padding_[sizeof(LegacyQueue::Producer) - sizeof(Pending)];
    };
    static_assert(sizeof(ThreadQueue) == sizeof(LegacyQueue::Producer) && alignof(ThreadQueue) == alignof(LegacyQueue::Producer));

    class Iterator {
    public:
        explicit Iterator(Block* block) noexcept : block_(block) {}
        ObjHeader** operator*() const noexcept { return block_->slots[index_]; }
        Iterator& operator++() noexcept {
            if (++index_ == block_->count) {
                block_ = block_->next;
                index_ = 0;
            }
            return *this;
        }
        bool operator==(const Iterator& other) const noexcept { return block_ == other.block_ && index_ == other.index_; }
        bool operator!=(const Iterator& other) const noexcept { return !(*this == other); }

    private:
        Block* block_;
        size_t index_ = 0;
    };

    struct Iterable {
        Block* head;
        Iterator begin() const noexcept { return Iterator(head); }
        Iterator end() const noexcept { return Iterator(nullptr); }
    };

    Iterable LockForIter() noexcept { return {head_.load(std::memory_order_acquire)}; }
    const std::atomic<Block*>* publishedBlocks() const noexcept { return &head_; }
    void ClearForTests() noexcept;
#else
    class ThreadQueue : public MultiSourceQueue<ObjHeader**, Mutex>::Producer {
    public:
        explicit ThreadQueue(GlobalsRegistry& registry) : Producer(registry.globals_) {}
        // Do not add fields as this is just a wrapper and Producer does not have virtual destructor.
    };

    using Iterable = MultiSourceQueue<ObjHeader**, Mutex>::Iterable;

    using Iterator = MultiSourceQueue<ObjHeader**, Mutex>::Iterator;

#endif

    GlobalsRegistry();
    ~GlobalsRegistry();

    static GlobalsRegistry& Instance() noexcept;

    void RegisterStorageForGlobal(mm::ThreadData* threadData, ObjHeader** location) noexcept;

    // Collect globals from thread corresponding to `threadData`. Must be called by the thread
    // when it's asked by GC to stop.
    void ProcessThread(mm::ThreadData* threadData) noexcept;

#ifdef KONAN_RUST_RUNTIME
private:
    std::atomic<Block*> head_ = nullptr;
    [[maybe_unused]] std::byte padding_[sizeof(LegacyQueue) - sizeof(head_)];
#else
    // Lock registry for safe iteration.
    // TODO: Iteration over `globals_` will be slow, because it's `std::list` collected at different times from
    // different threads, and so the nodes are all over the memory. Use metrics to understand how
    // much of a problem is it.
    Iterable LockForIter() noexcept { return globals_.LockForIter(); }

    void ClearForTests() { globals_.ClearForTests(); }

private:
    // TODO: Add-only MultiSourceQueue can be made more efficient. Measure, if it's a problem.
    MultiSourceQueue<ObjHeader**, Mutex> globals_;
#endif
};

#ifdef KONAN_RUST_RUNTIME
static_assert(sizeof(GlobalsRegistry) == sizeof(GlobalsRegistry::LegacyQueue));
static_assert(alignof(GlobalsRegistry) == alignof(GlobalsRegistry::LegacyQueue));
#endif

} // namespace mm
} // namespace kotlin

#endif // RUNTIME_MM_GLOBALS_REGISTRY_H
