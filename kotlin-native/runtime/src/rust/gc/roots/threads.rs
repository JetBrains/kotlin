/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Dense registry for the collector. The runtime still owns each pinned
//! ThreadData. Registration is in native state, before the first transition
//! to runnable. Unregistration in native state holds this same lock until
//! destruction has published globals, external references and page handoffs.
//! The collector never needs the C++ thread-list lock.

use super::{globals, scan_thread, Frame, KRef, ThreadRootCounts, ThreadRoots};
use crate::{external, heap, safepoint::suspension::wait_for_mutator, sync::StaticMutex};
use core::cell::UnsafeCell;
use core::ptr;
use core::sync::atomic::AtomicI32;

extern "C" {
    fn malloc(bytes: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

#[cfg(not(test))]
extern "C" {
    fn Kotlin_rust_gc_logThreadRootsEnabled() -> bool;
    fn Kotlin_rust_gc_logThreadRoots(handle: *mut u8, thread: *mut u8, counts: ThreadRootCounts);
}

#[repr(C)]
#[derive(Default)]
struct TlsRoots {
    data: *const KRef,
    len: usize,
}

// Matches RustThread in mm/ThreadRegistry.cpp. Only the state word is
// accessible on a running mutator. The frame pointer and TLS span can both
// change between pauses. Never retain their contents after resumption.
#[repr(C)]
#[derive(Clone, Copy, Default)]
struct Thread {
    thread: *mut u8,
    state: *const AtomicI32,
    frame: *const *const Frame,
    tls: *const TlsRoots,
    mutator: *mut heap::Mutator,
    local_refs: *mut external::Chain,
    global_refs: *const external::Chain,
    globals: *mut globals::Pending,
}

const _: () = assert!(size_of::<Thread>() == 64 && size_of::<TlsRoots>() == 16);

impl Thread {
    #[inline]
    unsafe fn capture(&self, snapshot: &mut ThreadRoots) -> ThreadRootCounts {
        external::Kotlin_Rust_rcPublish(&*self.global_refs, &mut *self.local_refs);
        let tls = &*self.tls;
        scan_thread(snapshot, self.frame.read(), tls.data, tls.len)
    }
}

struct Table {
    data: *mut Thread,
    len: usize,
    capacity: usize,
}

impl Table {
    const fn new() -> Self {
        Self {
            data: ptr::dangling_mut(),
            len: 0,
            capacity: 0,
        }
    }

    fn entries(&self) -> &[Thread] {
        // The first len entries are initialized. The empty table still
        // has a non-null, aligned pointer.
        unsafe { core::slice::from_raw_parts(self.data, self.len) }
    }

    unsafe fn register(&mut self, thread: Thread) {
        if self.len == self.capacity {
            // Grow only on registration. No allocator calls during a pause.
            if self.capacity > isize::MAX as usize / (2 * size_of::<Thread>()) {
                abort();
            }
            let capacity = (2 * self.capacity).max(8);
            let data = malloc(capacity * size_of::<Thread>()).cast::<Thread>();
            if data.is_null() {
                abort();
            }
            if self.len != 0 {
                ptr::copy_nonoverlapping(self.data, data, self.len);
                free(self.data.cast());
            }
            self.data = data;
            self.capacity = capacity;
        }
        self.data.add(self.len).write(thread);
        self.len += 1;
    }

    unsafe fn remove(&mut self, thread: *mut u8) {
        // A short-lived native attachment is usually the newest entry.
        let Some(index) = self.entries().iter().rposition(|t| t.thread == thread) else {
            abort();
        };
        self.len -= 1;
        if self.len == 0 {
            free(self.data.cast());
            *self = Self::new();
        } else if index != self.len {
            self.data.add(index).write(self.data.add(self.len).read());
        }
    }

    unsafe fn wait(&self, current: *mut u8) {
        for entry in self.entries() {
            if entry.thread != current {
                wait_for_mutator(&*entry.state);
            }
        }
    }
}

struct Registry {
    lock: StaticMutex,
    table: UnsafeCell<Table>,
}

// The lock pins all borrowed pointers and guards structural changes.
// No Rust borrow of the table can escape a call to with().
unsafe impl Sync for Registry {}

impl Registry {
    const fn new() -> Self {
        Self {
            lock: StaticMutex::new(),
            table: UnsafeCell::new(Table::new()),
        }
    }

    #[inline]
    fn with(&'static self, action: impl FnOnce(&mut Table)) {
        let _guard = self.lock.lock();
        action(unsafe { &mut *self.table.get() });
    }
}

static REGISTRY: Registry = Registry::new();

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_registerThread(thread: &Thread) {
    REGISTRY.with(|table| table.register(*thread));
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unregisterThread(
    thread: *mut u8,
    registry: *mut u8,
    node: *mut u8,
    erase: unsafe extern "C" fn(*mut u8, *mut u8),
) {
    REGISTRY.with(|table| {
        table.remove(thread);
        erase(registry, node);
    });
}

#[export_name = "Kotlin_Rust_waitForThreads"]
pub(in super::super) unsafe extern "C" fn wait_for_threads(current: *mut u8) {
    // A later registration is initially native and must still pass the
    // suspension handshake before accessing its roots or allocator.
    REGISTRY.with(|table| table.wait(current));
}

// Keep the table pinned from the suspension handshake through root capture.
// Unlocking and reacquiring here would let a detaching thread run its entire
// destructor on the critical path of an otherwise short pause.
pub(in super::super) unsafe fn wait_and_capture(
    snapshot: &mut ThreadRoots,
    _handle: *mut u8,
    suspended: impl FnOnce(),
) {
    REGISTRY.with(|table| {
        table.wait(ptr::null_mut());
        suspended();
        #[cfg(not(test))]
        let debug = Kotlin_rust_gc_logThreadRootsEnabled();
        for entry in table.entries() {
            globals::Kotlin_Rust_publishGlobals(&mut *entry.globals);
            let _counts = entry.capture(snapshot);
            #[cfg(not(test))]
            if debug {
                Kotlin_rust_gc_logThreadRoots(_handle, entry.thread, _counts);
            }
        }
    });
}

pub(in super::super) unsafe fn reset_mutators() {
    // After this point a departing thread has no cached pages to hand
    // off. A thread that registers before resume starts with empty caches.
    REGISTRY.with(|table| {
        for entry in table.entries() {
            heap::reset_mutator(&mut *entry.mutator);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use core::cell::Cell;
    use core::sync::atomic::{
        AtomicBool, AtomicUsize,
        Ordering::{Relaxed, Release},
    };
    use std::{sync::Barrier, thread};

    #[test]
    fn registrations_grow_and_middle_removals_leave_dense_coverage() {
        let mut table = Table::new();
        let mut ids = [0u8; 91];
        unsafe {
            for id in &mut ids {
                table.register(Thread {
                    thread: id,
                    ..Thread::default()
                });
            }
            for id in ids.iter_mut().step_by(2) {
                table.remove(id);
            }
            assert_eq!(table.entries().len(), ids.len() / 2);
            for id in ids.iter_mut().skip(1).step_by(2) {
                table.remove(id);
            }
        }
        assert_eq!((table.len, table.capacity), (0, 0));
    }

    #[test]
    fn wait_skips_the_requester_and_synchronizes_with_the_mutator() {
        let mut table = Table::new();
        let requester_state = AtomicI32::new(0);
        let state = AtomicI32::new(0);
        let root = AtomicUsize::new(0);
        let mut requester = 0;
        let mut mutator = 0;
        unsafe {
            table.register(Thread {
                thread: &mut requester,
                state: &requester_state,
                ..Thread::default()
            });
            table.register(Thread {
                thread: &mut mutator,
                state: &state,
                ..Thread::default()
            });
            thread::scope(|scope| {
                scope.spawn(|| {
                    root.store(42, Relaxed);
                    state.store(1, Release);
                });
                table.wait(&mut requester);
                assert_eq!(root.load(Relaxed), 42);
            });
            table.remove(&mut requester);
            table.remove(&mut mutator);
        }
    }

    #[test]
    fn registration_observes_committed_and_cleared_tls_and_changing_frames() {
        #[repr(C)]
        struct TestFrame(Frame, KRef);
        let mut object = [ptr::null_mut::<u8>(); 2];
        let slot: KRef = object.as_mut_ptr().wrapping_add(1).cast();
        let slots = [slot, ptr::null_mut()];
        let mut frame = TestFrame(
            Frame {
                previous: ptr::null_mut(),
                parameters: 0,
                count: (super::super::FRAME_WORDS + 1) as i32,
            },
            slot,
        );
        let top = Cell::new(ptr::null());
        let tls = Cell::new(TlsRoots::default());
        let mut local = external::Chain::default();
        let all = external::Chain::default();
        let descriptor = Thread {
            frame: top.as_ptr(),
            tls: tls.as_ptr(),
            local_refs: &mut local,
            global_refs: &all,
            ..Thread::default()
        };
        let mut snapshot = ThreadRoots::new();
        unsafe {
            assert_eq!(descriptor.capture(&mut snapshot).tls, 0);
            top.set(ptr::from_mut(&mut frame).cast());
            tls.set(TlsRoots {
                data: slots.as_ptr(),
                len: slots.len(),
            });
            let counts = descriptor.capture(&mut snapshot);
            assert_eq!((counts.stack, counts.tls), (1, 1));
            top.set(ptr::null());
            tls.set(TlsRoots::default());
            let counts = descriptor.capture(&mut snapshot);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn snapshot_boundary_runs_after_suspension_and_before_scanning() {
        let state = AtomicI32::new(0);
        let top = ptr::null();
        let tls = Cell::new(TlsRoots::default());
        let mut local = external::Chain::default();
        let all = external::Chain::default();
        let mut globals = globals::Pending::default();
        let mut id = 0;
        let descriptor = Thread {
            thread: &mut id,
            state: &state,
            frame: &top,
            tls: tls.as_ptr(),
            mutator: ptr::null_mut(),
            local_refs: &mut local,
            global_refs: &all,
            globals: &mut globals,
        };
        let mut object = [ptr::null_mut::<u8>(); 2];
        let slot: KRef = object.as_mut_ptr().wrapping_add(1).cast();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            Kotlin_Rust_registerThread(&descriptor);
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                wait_and_capture(&mut snapshot, ptr::null_mut(), || {
                    assert_eq!(state.load(Relaxed), 1);
                    tls.set(TlsRoots {
                        data: &slot,
                        len: 1,
                    });
                });
            });
            REGISTRY.with(|table| table.remove(descriptor.thread));
            assert_eq!(snapshot.counts.tls, 1);
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn a_departing_thread_finishes_handing_off_pages_before_reset() {
        static REGISTRY: Registry = Registry::new();
        let removing = Barrier::new(2);
        let handed_off = AtomicBool::new(false);
        thread::scope(|scope| {
            scope.spawn(|| unsafe {
                let mut id = 0;
                REGISTRY.with(|table| {
                    table.register(Thread {
                        thread: &mut id,
                        ..Thread::default()
                    });
                });
                REGISTRY.with(|table| {
                    table.remove(&mut id);
                    removing.wait();
                    thread::yield_now();
                    handed_off.store(true, Relaxed);
                });
            });
            removing.wait();
            REGISTRY.with(|table| {
                assert!(table.entries().is_empty());
                assert!(handed_off.load(Relaxed));
            });
        });
    }
}
