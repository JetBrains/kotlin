/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Global slots are add-only and live until program exit. Append to private
//! blocks during registration, then publish whole chains in constant time.
//! The marker and memory dumper traverse immutable blocks without a lock.

use super::{KRef, MarkStack};
use core::mem::MaybeUninit;
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::*};

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

const SLOTS: usize = 64;

// The C++ memory dump iterator shares these layouts (GlobalsRegistry.hpp).
#[repr(C)]
pub(in super::super) struct Block {
    next: *mut Block,
    count: usize,
    slots: [MaybeUninit<*mut KRef>; SLOTS],
}

#[repr(C)]
#[derive(Default)]
pub(super) struct Pending {
    published: *const AtomicPtr<Block>,
    first: *mut Block,
    last: *mut Block,
}

const _: () = assert!(size_of::<Block>() == 528 && size_of::<Pending>() == 24);

impl Pending {
    pub(super) fn new(published: *const AtomicPtr<Block>) -> Self {
        Self {
            published,
            ..Self::default()
        }
    }
}

#[no_mangle]
pub(super) unsafe extern "C" fn Kotlin_Rust_addGlobal(queue: &mut Pending, slot: *mut KRef) {
    if queue.first.is_null() || (*queue.first).count == SLOTS {
        let block = malloc(size_of::<Block>()).cast::<Block>();
        if block.is_null() {
            abort();
        }
        (*block).count = 0;
        (*block).next = queue.first;
        if queue.first.is_null() {
            queue.last = block;
        }
        queue.first = block;
    }
    let block = &mut *queue.first;
    block.slots.get_unchecked_mut(block.count).write(slot);
    block.count += 1;
}

// Requires exclusive access to the pending queue. Thread exit and explicit
// publication can race with a consumer that has already loaded its snapshot.
#[no_mangle]
pub(super) unsafe extern "C" fn Kotlin_Rust_publishGlobals(queue: &mut Pending) {
    if queue.first.is_null() {
        return;
    }
    let published = &*queue.published;
    let mut head = published.load(Relaxed);
    loop {
        (*queue.last).next = head;
        match published.compare_exchange_weak(head, queue.first, Release, Relaxed) {
            Ok(_) => break,
            Err(actual) => head = actual,
        }
    }
    queue.first = ptr::null_mut();
    queue.last = ptr::null_mut();
}

// Teardown and test resets require exclusive ownership of all blocks.
#[no_mangle]
pub(super) unsafe extern "C" fn Kotlin_Rust_freeGlobals(mut block: *mut Block) {
    while !block.is_null() {
        let next = (*block).next;
        free(block.cast());
        block = next;
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_clearPendingGlobals(queue: &mut Pending) {
    let old = core::mem::replace(queue, Pending::new(queue.published));
    Kotlin_Rust_freeGlobals(old.first);
}

pub(super) unsafe fn scan(work: &mut MarkStack, mut block: *const Block) -> u64 {
    let mut count = 0;
    while !block.is_null() {
        let slots = (*block).slots.as_ptr().cast();
        count += super::scan_slots(work, slots, (*block).count);
        block = (*block).next;
    }
    count
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::thread;

    #[test]
    fn published_prefixes_stay_intact_when_more_threads_publish() {
        let head = AtomicPtr::new(ptr::null_mut());
        let mut slots = [ptr::null_mut::<u8>(); 2 * SLOTS + 1];
        unsafe {
            let mut queue = Pending {
                published: &head,
                first: ptr::null_mut(),
                last: ptr::null_mut(),
            };
            for slot in &mut slots {
                Kotlin_Rust_addGlobal(&mut queue, slot);
            }
            assert!(head.load(Acquire).is_null());
            Kotlin_Rust_publishGlobals(&mut queue);
            let snapshot = head.load(Acquire);
            Kotlin_Rust_publishGlobals(&mut queue);
            // Give each producer a disjoint, stable slot. All blocks must
            // remain traversable even after the corresponding thread exits.
            let cells = [const { AtomicPtr::new(ptr::null_mut()) }; 16];
            thread::scope(|scope| {
                for cell in &cells {
                    let head = &head;
                    scope.spawn(move || {
                        let mut local = Pending {
                            published: head,
                            first: ptr::null_mut(),
                            last: ptr::null_mut(),
                        };
                        Kotlin_Rust_addGlobal(&mut local, cell.as_ptr());
                        Kotlin_Rust_publishGlobals(&mut local);
                    });
                }
            });
            let mut block = head.load(Acquire);
            for _ in &cells {
                assert_eq!((*block).count, 1);
                block = (*block).next;
            }
            assert_eq!(block, snapshot);
            assert_eq!((*block).count, 1);
            assert_eq!((*(*block).next).count, SLOTS);
            let mut work = MarkStack::new(super::super::END);
            assert_eq!(scan(&mut work, snapshot), 0);
            Kotlin_Rust_freeGlobals(head.load(Acquire));
        }
    }
}
