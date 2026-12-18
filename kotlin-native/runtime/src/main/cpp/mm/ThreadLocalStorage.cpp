/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/ThreadLocalStorage.hpp"
#include "Logging.hpp"

using namespace kotlin;

#ifdef KONAN_RUST_RUNTIME
extern "C" bool Kotlin_RustTLS_Add(mm::ThreadLocalStorage::Storage* storage, void* key, int size) noexcept;
extern "C" bool Kotlin_RustTLS_Commit(mm::ThreadLocalStorage::Storage* storage) noexcept;
extern "C" ObjHeader** Kotlin_RustTLS_Lookup(mm::ThreadLocalStorage::Storage* storage, void* key, int index) noexcept;
extern "C" bool Kotlin_RustTLS_Clear(mm::ThreadLocalStorage::Storage* storage) noexcept;
extern "C" void Kotlin_RustTLS_Release(mm::ThreadLocalStorage::Storage* storage) noexcept;

mm::ThreadLocalStorage::ThreadLocalStorage() noexcept = default;

mm::ThreadLocalStorage::~ThreadLocalStorage() noexcept {
    // Normal thread exit has already cleared TLS in runnable state.
    if (storage_.slots) Kotlin_RustTLS_Release(&storage_);
}

void mm::ThreadLocalStorage::AddRecord(Key key, int size) noexcept {
    RuntimeLogDebug({kTagTLS}, "Add record key = %p, size = %d\n", key, size);
    bool added = Kotlin_RustTLS_Add(&storage_, key, size);
    RuntimeAssert(added, "Invalid TLS record, conflicting size or storage already committed");
}

void mm::ThreadLocalStorage::Commit() noexcept {
    RuntimeLogDebug({kTagTLS}, "Committed");
    bool committed = Kotlin_RustTLS_Commit(&storage_);
    RuntimeAssert(committed, "Storage must be in the building state");
}

void mm::ThreadLocalStorage::Clear() noexcept {
    RuntimeLogDebug({kTagTLS}, "Cleared");
    bool cleared = Kotlin_RustTLS_Clear(&storage_);
    RuntimeAssert(cleared, "Storage must be in the committed state");
}

ObjHeader** mm::ThreadLocalStorage::Lookup(Key key, int index) noexcept {
    RuntimeLogDebug({kTagTLS}, "Lookup key = %p, index = %d", key, index);
    auto* slot = Kotlin_RustTLS_Lookup(&storage_, key, index);
    RuntimeAssert(slot, "Invalid TLS record, index or uncommitted storage");
    return slot;
}
#else
class mm::ThreadLocalStorage::Index {
public:
    // Returns the previous size for a duplicate key, or -1 on insertion.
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
};

mm::ThreadLocalStorage::ThreadLocalStorage() noexcept = default;
mm::ThreadLocalStorage::~ThreadLocalStorage() noexcept = default;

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
    state_ = State::kCommitted;
}

void mm::ThreadLocalStorage::Clear() noexcept {
    RuntimeLogDebug({kTagTLS}, "Cleared");
    RuntimeAssert(state_ == State::kCommitted, "Storage must be in the committed state");
    // Just free the storage.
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
#endif
