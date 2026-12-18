/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Per-thread TLS index. Records are added during initialization, then only
//! queried. Keys are compiler-generated addresses. Values are offsets into
//! the ordered root storage owned by ThreadLocalStorage.cpp.

use core::mem::size_of;

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

#[repr(C)]
struct Index {
    slots: *mut Slot,
    capacity: usize,
    len: usize,
}

#[derive(Clone, Copy)]
struct Slot {
    key: usize,
    offset: i32,
    // Zero denotes an unused slot. A TLS record with size zero is valid.
    size_plus_one: u32,
}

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

// ThreadLocalStorage owns one zero-initialized Index per thread. Its owner
// serializes all operations and releases the table once at thread teardown.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustTLS_Add(
    index: &mut Index,
    key: *mut u8,
    offset: i32,
    size: i32,
) -> i32 {
    if index.len >= index.capacity - index.capacity / 4 {
        index.grow();
    }
    let slot = index.probe(key.addr());
    if (*slot).size_plus_one != 0 {
        return ((*slot).size_plus_one - 1) as i32;
    }
    slot.write(Slot {
        key: key.addr(),
        offset,
        size_plus_one: size as u32 + 1,
    });
    index.len += 1;
    -1
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustTLS_Lookup(
    index: &Index,
    key: *mut u8,
    offset: &mut i32,
    size: &mut i32,
) -> bool {
    if index.capacity == 0 {
        return false;
    }
    let slot = &*index.probe(key.addr());
    if slot.size_plus_one == 0 {
        return false;
    }
    *offset = slot.offset;
    *size = (slot.size_plus_one - 1) as i32;
    true
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustTLS_Release(index: &mut Index) {
    free(index.slots.cast());
}

#[cfg(test)]
mod tests {
    use super::*;
    use core::ptr;

    #[test]
    fn growth_collisions_and_duplicates_preserve_offsets() {
        let mut index = Index {
            slots: ptr::null_mut(),
            capacity: 0,
            len: 0,
        };
        let key = |n: usize| ptr::without_provenance_mut((n + 1) * 4096);
        let mut offset = 0;
        let mut size = 0;
        unsafe {
            assert!(!Kotlin_RustTLS_Lookup(
                &index,
                key(0),
                &mut offset,
                &mut size
            ));
            for n in 0..1024 {
                let start = (n * 7) as i32;
                let len = (n % 7) as i32;
                assert_eq!(Kotlin_RustTLS_Add(&mut index, key(n), start, len), -1);
                assert_eq!(Kotlin_RustTLS_Add(&mut index, key(n), -1, 42), len);
            }
            assert_eq!(index.len, 1024);
            for n in (0..1024).rev() {
                assert!(Kotlin_RustTLS_Lookup(
                    &index,
                    key(n),
                    &mut offset,
                    &mut size
                ));
                assert_eq!((offset, size), ((n * 7) as i32, (n % 7) as i32));
            }
            assert!(!Kotlin_RustTLS_Lookup(
                &index,
                key(2048),
                &mut offset,
                &mut size
            ));
            Kotlin_RustTLS_Release(&mut index);
        }
    }
}
