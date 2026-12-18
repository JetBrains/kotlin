/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Per-thread Kotlin root storage. Registration assigns contiguous offsets,
//! then commit allocates the zeroed span once. The owner mutates this state
//! only while runnable. A collector can read the pinned span while suspended.

use crate::{
    gc::threads,
    logging::{log, DEBUG, TLS},
    KRef,
};
use core::ptr;

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

const BUILDING: u32 = 0;
const COMMITTED: u32 = 1;
const CLEARED: u32 = 2;

#[repr(C)]
#[derive(Default)]
struct Index {
    slots: *mut Slot,
    capacity: usize,
    len: u32,
    size: i32,
}

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct Slot {
    key: usize,
    offset: i32,
    // Zero denotes an unused slot. A TLS record with size zero is valid.
    size_plus_one: u32,
}

#[repr(C)]
#[derive(Default)]
pub(crate) struct Storage {
    pub(crate) data: *mut KRef,
    pub(crate) len: usize,
    index: Index,
    // Until a second key arrives the first record needs no hash table.
    // Once committed, cache the actual slot base and bound together.
    cached_key: usize,
    cached_base: *mut KRef,
    cached_size: u32,
    phase: u32,
}

const _: () = assert!(size_of::<Storage>() == 64 && align_of::<Storage>() == 8);

impl Index {
    // At most 3/4 full. No tombstones are necessary because records are
    // never removed. Use high product bits to spread nearby aligned keys.
    #[inline]
    unsafe fn probe(&self, key: usize) -> *mut Slot {
        let hash = key.wrapping_mul(0x9e37_79b9_7f4a_7c15);
        let mut i = hash >> (self.capacity.leading_zeros() + 1);
        loop {
            let slot = self.slots.add(i);
            if (*slot).size_plus_one == 0 || (*slot).key == key {
                return slot;
            }
            i = (i + 1) & (self.capacity - 1);
        }
    }

    unsafe fn grow(&mut self) {
        let old = self.slots;
        let old_capacity = self.capacity;
        if old_capacity > isize::MAX as usize / size_of::<Slot>() / 2 {
            abort();
        }
        self.capacity = (old_capacity * 2).max(8);
        self.slots = calloc(self.capacity, size_of::<Slot>()).cast();
        if self.slots.is_null() {
            abort();
        }
        for i in 0..old_capacity {
            let slot = old.add(i).read();
            if slot.size_plus_one != 0 {
                self.probe(slot.key).write(slot);
            }
        }
        free(old.cast());
    }
}

// The registered attachment and standalone views both start zeroed.
#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_RustTLS_Add(
    storage: &mut Storage,
    key: *mut u8,
    size: i32,
) -> bool {
    if storage.phase != BUILDING || size < 0 {
        return false;
    }
    let index = &mut storage.index;
    if index.len == 0 {
        storage.cached_key = key.addr();
        index.len = 1;
        index.size = size;
        return true;
    }
    let mut vacant = ptr::null_mut();
    if index.capacity == 0 {
        if storage.cached_key == key.addr() {
            return index.size == size;
        }
    } else {
        vacant = index.probe(key.addr());
        if (*vacant).size_plus_one != 0 {
            return (*vacant).size_plus_one == size as u32 + 1;
        }
    }
    let Some(total) = index.size.checked_add(size) else {
        return false;
    };
    if index.len == u32::MAX {
        return false;
    }
    // Check duplicates and overflow before allocating or growing the index.
    if index.len as usize >= index.capacity - index.capacity / 4 {
        index.grow();
        if index.len == 1 {
            index.probe(storage.cached_key).write(Slot {
                key: storage.cached_key,
                offset: 0,
                size_plus_one: index.size as u32 + 1,
            });
        }
        vacant = index.probe(key.addr());
    }
    vacant.write(Slot {
        key: key.addr(),
        offset: index.size,
        size_plus_one: size as u32 + 1,
    });
    index.size = total;
    index.len += 1;
    true
}

#[export_name = "Kotlin_RustTLS_Commit"]
pub(crate) unsafe extern "C" fn commit(storage: &mut Storage) -> bool {
    if storage.phase != BUILDING {
        return false;
    }
    if storage.index.size != 0 {
        let len = storage.index.size as usize;
        let data = calloc(len, size_of::<KRef>()).cast::<KRef>();
        if data.is_null() {
            abort();
        }
        storage.data = data;
        storage.len = len;
        storage.cached_base = data;
        storage.cached_size = if storage.index.capacity == 0 {
            len as u32
        } else {
            (*storage.index.probe(storage.cached_key)).size_plus_one - 1
        };
    }
    storage.phase = COMMITTED;
    true
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_RustTLS_Lookup(
    storage: &mut Storage,
    key: *mut u8,
    index: i32,
) -> *mut KRef {
    lookup(storage, key, index)
}

#[inline]
pub(crate) unsafe fn lookup(storage: &mut Storage, key: *mut u8, index: i32) -> *mut KRef {
    if storage.cached_key != key.addr() {
        return lookup_other(storage, key.addr(), index);
    }
    // A nonzero bound implies a committed span. Clearing invalidates
    // both fields. The unsigned comparison also rejects negative indices.
    if index as u32 >= storage.cached_size {
        return ptr::null_mut();
    }
    storage.cached_base.add(index as usize)
}

// Keep the hash and linear probe out of generated field accessors.
#[inline(never)]
unsafe fn lookup_other(storage: &mut Storage, key: usize, index: i32) -> *mut KRef {
    if storage.data.is_null() || storage.index.capacity == 0 {
        return ptr::null_mut();
    }
    let record = storage.index.probe(key).read();
    if record.size_plus_one == 0 || index as u32 >= record.size_plus_one - 1 {
        return ptr::null_mut();
    }
    let base = storage.data.add(record.offset as usize);
    storage.cached_key = key;
    storage.cached_base = base;
    storage.cached_size = record.size_plus_one - 1;
    base.add(index as usize)
}

#[export_name = "Kotlin_RustTLS_Clear"]
pub(crate) unsafe extern "C" fn clear(storage: &mut Storage) -> bool {
    if storage.phase != COMMITTED {
        return false;
    }
    Kotlin_RustTLS_Release(storage);
    true
}

// Most registered threads have already cleared their slots while runnable.
// A direct registry client may exit without committing or clearing TLS.
pub(crate) unsafe fn release_if_needed(storage: &mut Storage) {
    if storage.phase != CLEARED {
        Kotlin_RustTLS_Release(storage);
    }
}

// Also covers teardown before commit and standalone ThreadLocalStorage.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustTLS_Release(storage: &mut Storage) {
    let old = core::mem::take(storage);
    storage.phase = CLEARED;
    free(old.data.cast());
    if !old.index.slots.is_null() {
        free(old.index.slots.cast());
    }
}

// Compiler ABI. Initializers act on the supplied MemoryState, which is the
// pinned registry node. Ordinary Kotlin accesses use compiler TLS directly.
#[no_mangle]
unsafe extern "C" fn AddTLSRecord(node: *mut u8, key: *mut u8, size: i32) {
    log!(
        DEBUG,
        [TLS],
        "Add record key = %p, size = %lld\n",
        key,
        size
    );
    let ok = Kotlin_RustTLS_Add(&mut *threads::tls(node), key, size);
    threads::check(
        ok,
        c"Invalid TLS record, conflicting size or storage already committed",
    );
}

#[no_mangle]
unsafe extern "C" fn CommitTLSStorage(node: *mut u8) {
    log!(DEBUG, [TLS], "Committed");
    let ok = commit(&mut *threads::tls(node));
    threads::check(ok, c"Storage must be in the building state");
}

#[no_mangle]
unsafe extern "C" fn ClearTLS(node: *mut u8) {
    log!(DEBUG, [TLS], "Cleared");
    let ok = clear(&mut *threads::tls(node));
    threads::check(ok, c"Storage must be in the committed state");
}

#[no_mangle]
unsafe extern "C" fn LookupTLS(key: *mut u8, index: i32) -> *mut KRef {
    log!(DEBUG, [TLS], "Lookup key = %p, index = %lld", key, index);
    let slot = lookup(&mut *threads::current_tls(), key, index);
    threads::check(
        !slot.is_null(),
        c"Invalid TLS record, index or uncommitted storage",
    );
    slot
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn single_module_needs_no_index_even_on_direct_detach() {
        let mut storage = Storage::default();
        let key = ptr::null_mut();
        let other = ptr::dangling_mut();
        unsafe {
            assert!(Kotlin_RustTLS_Add(&mut storage, key, 2));
            assert!(Kotlin_RustTLS_Add(&mut storage, key, 2));
            assert!(!Kotlin_RustTLS_Add(&mut storage, key, 0));
            assert!(!Kotlin_RustTLS_Add(&mut storage, other, i32::MAX));
            assert!(lookup(&mut storage, key, 0).is_null());
            assert!(commit(&mut storage));
            assert_eq!(storage.len, 2);
            assert_eq!(lookup(&mut storage, key, 1), storage.data.add(1));
            assert!(lookup(&mut storage, key, -1).is_null());
            assert!(lookup(&mut storage, key, 2).is_null());
            assert!(lookup(&mut storage, other, 0).is_null());
            assert_eq!(storage.index.capacity, 0);
            assert!(storage.index.slots.is_null());
            release_if_needed(&mut storage);
            assert!(storage.data.is_null());
            assert_eq!(storage.len, 0);
            assert!(lookup(&mut storage, key, 0).is_null());
            assert!(!commit(&mut storage));
            release_if_needed(&mut storage);
        }
    }

    #[test]
    fn only_distinct_keys_promote_or_grow_the_index() {
        let mut storage = Storage::default();
        let key = ptr::without_provenance_mut;
        unsafe {
            assert!(Kotlin_RustTLS_Add(&mut storage, key(0), 0));
            assert!(Kotlin_RustTLS_Add(&mut storage, key(0), 0));
            assert_eq!(storage.index.capacity, 0);
            for n in 1..6 {
                assert!(Kotlin_RustTLS_Add(&mut storage, key(n), 1));
            }
            assert_eq!((storage.index.len, storage.index.capacity), (6, 8));
            assert!(Kotlin_RustTLS_Add(&mut storage, key(5), 1));
            assert!(!Kotlin_RustTLS_Add(&mut storage, key(5), 2));
            assert!(!Kotlin_RustTLS_Add(&mut storage, key(6), i32::MAX));
            assert_eq!((storage.index.len, storage.index.capacity), (6, 8));
            assert!(Kotlin_RustTLS_Add(&mut storage, key(6), 1));
            assert_eq!((storage.index.len, storage.index.capacity), (7, 16));
            assert!(lookup(&mut storage, key(1), 0).is_null());
            assert!(commit(&mut storage));
            assert!(lookup(&mut storage, key(0), 0).is_null());
            assert_eq!(lookup(&mut storage, key(6), 0), storage.data.add(5));
            assert_eq!(lookup(&mut storage, key(1), 0), storage.data);
            assert!(clear(&mut storage));
        }
    }

    #[test]
    fn growth_collisions_and_duplicates_preserve_offsets() {
        let mut storage = Storage::default();
        let key = |n: usize| ptr::without_provenance_mut((n + 1) * 4096);
        unsafe {
            let mut total = 0;
            for n in 0..1024 {
                let len = (n % 7) as i32;
                assert!(Kotlin_RustTLS_Add(&mut storage, key(n), len));
                assert!(Kotlin_RustTLS_Add(&mut storage, key(n), len));
                assert!(!Kotlin_RustTLS_Add(&mut storage, key(n), len + 1));
                total += len as usize;
            }
            assert_eq!(storage.index.len, 1024);
            assert!(storage.data.is_null());
            assert!(commit(&mut storage));
            assert_eq!(storage.len, total);
            for n in (0..1024).rev() {
                let len = (n % 7) as i32;
                total -= len as usize;
                for i in 0..len {
                    let slot = Kotlin_RustTLS_Lookup(&mut storage, key(n), i);
                    assert_eq!(slot, storage.data.add(total + i as usize));
                    assert!(slot.read().is_null());
                    slot.write(key(n));
                    assert_eq!(
                        Kotlin_RustTLS_Lookup(&mut storage, key(n), i).read(),
                        key(n)
                    );
                }
                assert!(Kotlin_RustTLS_Lookup(&mut storage, key(n), len).is_null());
                assert!(Kotlin_RustTLS_Lookup(&mut storage, key(n), -1).is_null());
            }
            assert_eq!(total, 0);
            assert!(Kotlin_RustTLS_Lookup(&mut storage, key(2048), 0).is_null());
            assert!(clear(&mut storage));
            assert!(storage.data.is_null());
            assert!(storage.index.slots.is_null());
            assert_eq!(storage.len, 0);
        }
    }

    #[test]
    fn lifecycle_invalidates_cache_and_rejects_invalid_transitions() {
        let mut storage = Storage::default();
        let key = ptr::null_mut();
        unsafe {
            assert!(!clear(&mut storage));
            assert!(!Kotlin_RustTLS_Add(&mut storage, key, -1));
            assert!(Kotlin_RustTLS_Add(&mut storage, key, 1));
            assert!(!Kotlin_RustTLS_Add(
                &mut storage,
                ptr::dangling_mut(),
                i32::MAX
            ));
            assert!(Kotlin_RustTLS_Lookup(&mut storage, key, 0).is_null());
            assert!(commit(&mut storage));
            assert!(!commit(&mut storage));
            assert!(!Kotlin_RustTLS_Add(&mut storage, key, 1));
            assert_eq!(Kotlin_RustTLS_Lookup(&mut storage, key, 0), storage.data);
            assert!(clear(&mut storage));
            assert!(!clear(&mut storage));
            assert!(!commit(&mut storage));
            assert!(Kotlin_RustTLS_Lookup(&mut storage, key, 0).is_null());
        }
    }

    #[test]
    fn empty_commit_and_unfinished_teardown_have_no_live_slots() {
        let mut storage = Storage::default();
        let mut unfinished = Storage::default();
        unsafe {
            assert!(commit(&mut storage));
            assert!(storage.data.is_null());
            assert!(clear(&mut storage));
            assert!(Kotlin_RustTLS_Add(&mut unfinished, ptr::dangling_mut(), 1));
            Kotlin_RustTLS_Release(&mut unfinished);
            assert!(unfinished.index.slots.is_null());
            assert!(unfinished.data.is_null());
        }
    }
}
