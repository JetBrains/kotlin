/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#ifndef RUNTIME_MM_THREAD_LOCAL_STORAGE_H
#define RUNTIME_MM_THREAD_LOCAL_STORAGE_H

#include <cstddef>
#include <unordered_map>
#include <utility>
#include <vector>

#include "Memory.h"
#include "Types.h"
#include "Utils.hpp"

namespace kotlin {
namespace mm {

#ifdef KONAN_RUST_RUNTIME
// ThreadData embeds a non-owning view. Rust releases any remaining
// backing allocations after the thread is no longer visible to the GC.
class ThreadLocalStorageView : Pinned {
#else
class ThreadLocalStorage : Pinned {
#endif
public:
    using Key = void*;

#ifndef KONAN_RUST_RUNTIME
    ThreadLocalStorage() noexcept;
    ~ThreadLocalStorage() noexcept;
#endif

    class Iterator {
    public:
#ifdef KONAN_RUST_RUNTIME
        using Cursor = ObjHeader**;
#else
        using Cursor = std::vector<ObjHeader*>::iterator;
#endif
        explicit Iterator(Cursor iterator) : iterator_(iterator) {}

        ObjHeader** operator*() noexcept { return &*iterator_; }

        Iterator& operator++() noexcept {
            ++iterator_;
            return *this;
        }

        bool operator==(const Iterator& rhs) const noexcept { return iterator_ == rhs.iterator_; }
        bool operator!=(const Iterator& rhs) const noexcept { return iterator_ != rhs.iterator_; }

    private:
        Cursor iterator_;
    };

    // Add TLS record. Can only be called before `Commit`.
    void AddRecord(Key key, int size) noexcept;
    // Prepare storage for records added by `AddRecord`.
    void Commit() noexcept;
    // Clear storage. Can only be called after `Commit`.
    void Clear() noexcept;
    // Lookup value in storage. Can only be called after `Commit`.
    ObjHeader** Lookup(Key key, int index) noexcept;

#ifdef KONAN_RUST_RUNTIME
    // Mirrors rust/tls.rs. The collector borrows the first two fields
    // only while this thread is suspended. The owner mutates it via Rust.
    struct Storage {
        ObjHeader** data;
        size_t len;
        void* slots;
        size_t capacity;
        uint32_t records;
        int size;
        uintptr_t cachedKey;
        ObjHeader** cachedBase;
        uint32_t cachedSize;
        uint32_t phase;
    };
    static_assert(sizeof(Storage) == 64 && alignof(Storage) == 8);
    static_assert(offsetof(Storage, slots) == 16 && offsetof(Storage, cachedKey) == 40 && offsetof(Storage, phase) == 60);

    Storage* storage() noexcept { return &storage_; }
    Iterator begin() noexcept { return Iterator(storage_.data); }
    Iterator end() noexcept { return Iterator(storage_.data + storage_.len); }
#else
    Iterator begin() noexcept { return Iterator(storage_.begin()); }
    Iterator end() noexcept { return Iterator(storage_.end()); }
#endif

private:
#ifdef KONAN_RUST_RUNTIME
    Storage storage_{};
#else
    enum class State {
        kBuilding,
        kCommitted,
        kCleared,
    };

    struct Entry {
        int offset;
        int size;
    };

    using Map = std::unordered_map<Key, Entry>;
    ObjHeader** Lookup(Entry entry, int index) noexcept;

    std::vector<ObjHeader*> storage_;
    class Index;
    FlatPImpl<Index, sizeof(Map), alignof(Map)> index_;
    State state_ = State::kBuilding;
    int size_ = 0; // Only used in `State::kBuilding`
    std::pair<Key, Entry> lastKeyAndEntry_;
#endif
};

#ifdef KONAN_RUST_RUNTIME
// Standalone TLS (without a ThreadData) still needs an owner.
class ThreadLocalStorage final : public ThreadLocalStorageView {
public:
    ~ThreadLocalStorage() noexcept;
};
#else
using ThreadLocalStorageView = ThreadLocalStorage;
#endif

} // namespace mm
} // namespace kotlin

#endif // RUNTIME_MM_THREAD_LOCAL_STORAGE_H
