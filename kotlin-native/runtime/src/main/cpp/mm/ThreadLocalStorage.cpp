/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadLocalStorage.hpp"
#include "Logging.hpp"

using namespace kotlin;

#if KONAN_RUST_RUNTIME
// Matches Index in rust/tls.rs. Rust owns and resizes the table.
struct RustTLSIndex {
    void* slots = nullptr;
    size_t capacity = 0;
    size_t len = 0;
};

extern "C" int Kotlin_RustTLS_Add(RustTLSIndex* index, void* key, int offset, int size) noexcept;
extern "C" bool Kotlin_RustTLS_Lookup(const RustTLSIndex* index, void* key, int* offset, int* size) noexcept;
extern "C" void Kotlin_RustTLS_Release(RustTLSIndex* index) noexcept;
#endif

class mm::ThreadLocalStorage::Index {
public:
    // Returns the previous size for a duplicate key, or -1 on insertion.
#if KONAN_RUST_RUNTIME
    int add(Key key, Entry entry) noexcept { return Kotlin_RustTLS_Add(&table_, key, entry.offset, entry.size); }

    Entry lookup(Key key) const noexcept {
        Entry entry{};
        bool found = Kotlin_RustTLS_Lookup(&table_, key, &entry.offset, &entry.size);
        RuntimeAssert(found, "Unknown TLS key");
        return entry;
    }

    ~Index() noexcept { Kotlin_RustTLS_Release(&table_); }

    // Use spare space in the original map so ThreadData keeps its shared ABI.
    Roots roots_;

private:
    RustTLSIndex table_;
#else
    int add(Key key, Entry entry) noexcept {
        auto [it, inserted] = map_.try_emplace(key, entry);
        return inserted ? -1 : it->second.size;
    }

    Entry lookup(Key key) const noexcept {
        auto it = map_.find(key);
        RuntimeAssert(it != map_.end(), "Unknown TLS key");
        return it->second;
    }

private:
    Map map_;
#endif
};

mm::ThreadLocalStorage::ThreadLocalStorage() noexcept = default;
mm::ThreadLocalStorage::~ThreadLocalStorage() noexcept = default;

#if KONAN_RUST_RUNTIME
const mm::ThreadLocalStorage::Roots* mm::ThreadLocalStorage::roots() const noexcept {
    return &index_->roots_;
}
#endif

void mm::ThreadLocalStorage::AddRecord(Key key, int size) noexcept {
    RuntimeAssert(state_ == State::kBuilding, "Storage must be in the building state");
    RuntimeAssert(size >= 0, "Size cannot be negative");
    RuntimeLogDebug({kTagTLS}, "Add record key = %p, size = %d\n", key, size);
    int previousSize = index_->add(key, Entry{size_, size});
    if (previousSize != -1) {
        RuntimeAssert(previousSize == size, "Attempt to add TLS record with the same key, but different size");
        return;
    }
    size_ += size;
}

void mm::ThreadLocalStorage::Commit() noexcept {
    RuntimeLogDebug({kTagTLS}, "Committed");
    RuntimeAssert(state_ == State::kBuilding, "Storage must be in the building state");
    storage_.resize(size_);
#if KONAN_RUST_RUNTIME
    index_->roots_ = {storage_.data(), storage_.size()};
#endif
    state_ = State::kCommitted;
}

void mm::ThreadLocalStorage::Clear() noexcept {
    RuntimeLogDebug({kTagTLS}, "Cleared");
    RuntimeAssert(state_ == State::kCommitted, "Storage must be in the committed state");
    // Just free the storage.
#if KONAN_RUST_RUNTIME
    index_->roots_ = {};
#endif
    storage_.clear();
    state_ = State::kCleared;
}

ObjHeader** mm::ThreadLocalStorage::Lookup(Key key, int index) noexcept {
    RuntimeLogDebug({kTagTLS}, "Lookup key = %p, index = %d", key, index);
    RuntimeAssert(state_ == State::kCommitted, "Storage must be in the committed state");
    if (lastKeyAndEntry_.first == key) {
        return Lookup(lastKeyAndEntry_.second, index);
    }
    auto entry = index_->lookup(key);
    lastKeyAndEntry_ = {key, entry};
    return Lookup(entry, index);
}

ObjHeader** mm::ThreadLocalStorage::Lookup(Entry entry, int index) noexcept {
    RuntimeLogDebug({kTagTLS}, "Lookup entry = {%d, %d}, index = %d", entry.offset, entry.size, index);
    RuntimeAssert(index < entry.size, "Out of bounds TLS access");
    return &storage_[entry.offset + index];
}
