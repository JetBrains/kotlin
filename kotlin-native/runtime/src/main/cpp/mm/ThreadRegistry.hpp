/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#ifndef RUNTIME_MM_THREAD_REGISTRY_H
#define RUNTIME_MM_THREAD_REGISTRY_H

#include <pthread.h>

#include "Common.h"
#include "SingleLockList.hpp"
#include "Utils.hpp"

namespace kotlin {
namespace mm {

class ThreadData;

class ThreadRegistry final : private Pinned {
    using List = SingleLockList<ThreadData, std::recursive_mutex>;

public:
    // MemoryState and the current-thread fast path in shared bitcode use
    // Node::Get() directly. The representation is independent of ownership.
    using Node = List::Node;
#ifdef KONAN_RUST_RUNTIME
    class Mutex {
    public:
        void lock() noexcept;
        void unlock() noexcept;
    };

    class Iterator {
    public:
        using difference_type = std::ptrdiff_t;
        using value_type = ThreadData;
        using pointer = ThreadData*;
        using reference = ThreadData&;
        using iterator_category = std::forward_iterator_tag;

        explicit Iterator(size_t index) noexcept : index_(index) {}
        ThreadData& operator*() const noexcept;
        Iterator& operator++() noexcept {
            ++index_;
            return *this;
        }
        bool operator==(const Iterator& rhs) const noexcept { return index_ == rhs.index_; }
        bool operator!=(const Iterator& rhs) const noexcept { return index_ != rhs.index_; }

    private:
        size_t index_;
    };

    class Iterable : private MoveOnly {
    public:
        explicit Iterable(Mutex& mutex) noexcept : lock_(mutex) {}
        Iterator begin() const noexcept { return Iterator(0); }
        Iterator end() const noexcept;

    private:
        std::unique_lock<Mutex> lock_;
    };
#else
    using Mutex = std::recursive_mutex;
    using Iterable = List::Iterable;
#endif

    static ThreadRegistry& Instance() noexcept;

    Node* RegisterCurrentThread() noexcept;

    // `ThreadData` associated with `threadDataNode` cannot be used after this call.
    void Unregister(Node* threadDataNode) noexcept;

    // Locks `ThreadRegistry` for safe iteration.
    Iterable LockForIter() noexcept;

    std::unique_lock<Mutex> Lock() noexcept;

    // Try not to use these methods very often, as (1) thread local access can be slow on some platforms,
    // (2) TLS gets deallocated before our thread destruction hooks run.
    // Using this after `Unregister` for the thread has been called is undefined behaviour.
    // Using this by a thread which is not attached to the Kotlin runtime is undefined behaviour.
    ThreadData* CurrentThreadData() const noexcept;
    Node* CurrentThreadDataNode() const noexcept {
        RuntimeAssert(currentThreadDataNode_ != nullptr, "Thread is not attached to the runtime");
        return currentThreadDataNode_;
    }
    Node* CurrentThreadDataNodeOrNull() const noexcept { return currentThreadDataNode_; }

    static bool IsCurrentThreadRegistered() noexcept { return currentThreadDataNode_ != nullptr; }

    static void ClearCurrentThreadData() { currentThreadDataNode_ = nullptr; }

    // TODO(KT-72121): Remove this hack.
    static void SetCurrentThreadDataNode(Node* node) noexcept { currentThreadDataNode_ = node; }

    template <typename F>
    void waitAllThreads(F&& f) noexcept {
        // The aggressive scheduler is shared between both runtimes. Keep
        // the concrete iterator and its lock inside the selected runtime.
        auto predicate = [&f](ThreadData& thread) noexcept { return f(thread); };
        waitAllThreadsImpl(&predicate, [](void* context, ThreadData& thread) noexcept {
            return (*static_cast<decltype(predicate)*>(context))(thread);
        });
    }

    void PublishAll() noexcept;

private:
    friend class GlobalData;

    ThreadRegistry();
    ~ThreadRegistry();
    void waitAllThreadsImpl(void* context, bool (*predicate)(void*, ThreadData&) noexcept) noexcept;

    static THREAD_LOCAL_VARIABLE Node* currentThreadDataNode_;

#ifdef KONAN_RUST_RUNTIME
    // Preserve the offsets of subsequent GlobalData fields in shared
    // bitcode. Both layouts contain a distinct Pinned base subobject.
    struct alignas(List) Storage : private Pinned {
        Mutex mutex;
        std::byte padding[sizeof(List) - sizeof(Mutex)];
    };
    static_assert(sizeof(Storage) == sizeof(List));
    Storage storage_;
#else
    List list_;
#endif
};

} // namespace mm
} // namespace kotlin

#endif // RUNTIME_MM_THREAD_REGISTRY_H
