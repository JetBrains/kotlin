/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The aggressive policy schedules once per distinct stack of up to 16
//! return addresses. Capture outside the lock. A hit never allocates and
//! the table retains its capacity when the 100,000-site limit is reached.

use crate::sync::Mutex;
use core::cell::UnsafeCell;
use core::ptr;

const LIMIT: usize = 100_000;
const DEPTH: usize = 16;
type Trace = [usize; DEPTH];

extern "C" {
    fn calloc(count: usize, bytes: usize) -> *mut u8;
    fn free(memory: *mut u8);
    fn abort() -> !;
    #[cfg(not(target_os = "android"))]
    fn backtrace(addresses: *mut usize, count: i32) -> i32;
}

// Android did not provide execinfo.h at the minimum supported API level.
#[cfg(target_os = "android")]
#[inline(always)]
unsafe fn capture(addresses: &mut [usize; DEPTH + 1]) {
    struct Cursor {
        next: *mut usize,
        left: usize,
    }
    extern "C" {
        fn _Unwind_Backtrace(
            callback: unsafe extern "C" fn(*mut u8, *mut Cursor) -> i32,
            cursor: *mut Cursor,
        ) -> i32;
        fn _Unwind_GetIP(context: *mut u8) -> usize;
    }
    unsafe extern "C" fn visit(context: *mut u8, cursor: *mut Cursor) -> i32 {
        let cursor = &mut *cursor;
        if cursor.left == 0 {
            return 5; // _URC_END_OF_STACK
        }
        cursor.next.write(_Unwind_GetIP(context));
        cursor.next = cursor.next.add(1);
        cursor.left -= 1;
        0
    }
    _Unwind_Backtrace(
        visit,
        &mut Cursor {
            next: addresses.as_mut_ptr(),
            left: addresses.len(),
        },
    );
}

#[derive(Clone, Copy)]
struct Entry {
    hash: usize,
    trace: Trace,
}

impl Entry {
    fn new(trace: Trace) -> Self {
        let mut hash = 0usize;
        for pc in trace {
            hash = hash
                .rotate_left(5)
                .wrapping_add(pc)
                .wrapping_mul(0x517cc1b727220a95);
        }
        // Zero marks a vacant slot, including just after calloc or clear.
        Self {
            hash: hash.max(1),
            trace,
        }
    }
}

struct Table {
    entries: *mut Entry,
    capacity: usize,
    used: usize,
}

impl Table {
    // All accesses are serialized by the owning tracker. The table grows
    // by powers of two, keeping at least one free slot in every probe chain.
    unsafe fn insert(&mut self, entry: Entry, limit: usize) -> bool {
        if self.used >= limit {
            self.entries.write_bytes(0, self.capacity);
            self.used = 0;
        }
        if self.used * 5 >= self.capacity * 4 {
            let previous = self.entries;
            let old = self.capacity;
            self.capacity = (old * 2).max(64);
            self.entries = calloc(self.capacity, size_of::<Entry>()).cast();
            if self.entries.is_null() {
                abort();
            }
            self.used = 0;
            for index in 0..old {
                let item = &*previous.add(index);
                if item.hash != 0 {
                    self.place(item);
                }
            }
            free(previous.cast());
        }
        self.place(&entry)
    }

    unsafe fn place(&mut self, entry: &Entry) -> bool {
        let mut index = entry.hash;
        loop {
            let slot = &mut *self.entries.add(index & (self.capacity - 1));
            if slot.hash == 0 {
                *slot = *entry;
                self.used += 1;
                return true;
            }
            if slot.hash == entry.hash && slot.trace == entry.trace {
                return false;
            }
            index = index.wrapping_add(1);
        }
    }
}

pub(super) struct Tracker {
    lock: Mutex,
    table: UnsafeCell<Table>,
}

impl Tracker {
    pub(super) unsafe fn new() -> Self {
        Self {
            lock: Mutex::new(),
            table: UnsafeCell::new(Table {
                entries: ptr::null_mut(),
                capacity: 0,
                used: 0,
            }),
        }
    }

    pub(super) unsafe fn init(&self) {
        self.lock.init();
    }

    pub(super) unsafe fn destroy(&self) {
        self.lock.destroy();
        free((*self.table.get()).entries.cast());
    }

    #[inline(never)]
    pub(super) extern "C" fn first_visit(&self) -> bool {
        crate::platform::without_checks(|| unsafe {
            // Skip the capture frame. Zero padding distinguishes short
            // stacks without reading anything beyond the returned depth.
            let mut addresses = [0; DEPTH + 1];
            #[cfg(target_os = "android")]
            capture(&mut addresses);
            #[cfg(not(target_os = "android"))]
            backtrace(addresses.as_mut_ptr(), addresses.len() as i32);
            let mut trace = [0; DEPTH];
            trace.copy_from_slice(&addresses[1..]);
            let entry = Entry::new(trace);
            let _guard = self.lock.lock();
            (*self.table.get()).insert(entry, LIMIT)
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn distinct_outer_frames_collisions_growth_and_bounded_reset() {
        let mut table = Table {
            entries: ptr::null_mut(),
            capacity: 0,
            used: 0,
        };
        let entry = |caller| {
            let mut trace = [42; DEPTH];
            trace[DEPTH - 1] = caller;
            Entry { hash: 7, trace }
        };
        unsafe {
            for caller in 0..100 {
                assert!(table.insert(entry(caller), 101));
                assert!(!table.insert(entry(caller), 101));
            }
            assert!(table.insert(entry(100), 101));
            assert_eq!(table.used, 101);
            assert!(table.insert(entry(0), 101));
            assert_eq!(table.used, 1);
            free(table.entries.cast());
        }
    }
}
