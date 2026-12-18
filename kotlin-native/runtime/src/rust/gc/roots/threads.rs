/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One dense registry owns the lifetime of pinned runtime threads. The C++
//! adapter constructs and destroys each node in place. A native thread joins
//! before it can enter Kotlin. Detach must publish globals, external references
//! and page handoffs before releasing the registry lock.

use super::super::stats;
use super::{globals, scan_thread, Frame, KRef, ThreadRootCounts, ThreadRoots};
use crate::{external, heap, safepoint::suspension::wait_for_mutator, sync::StaticMutex};
use core::cell::UnsafeCell;
use core::ptr;
use core::sync::atomic::AtomicI32;

extern "C" {
    fn malloc(bytes: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
    fn Kotlin_Rust_constructThread(
        storage: *mut u8,
        id: usize,
        mutator: *mut u8,
        descriptor: *mut u8,
    );
    fn Kotlin_Rust_destroyThread(node: *mut u8);
}

#[repr(C)]
#[derive(Default)]
struct TlsRoots {
    data: *const KRef,
    len: usize,
}

// One allocation holds this prefix and the opaque C++ node. A table swap
// can update the index of a running mutator. Keep it outside Mutator so
// that this write never aliases the allocator's exclusive reference.
#[repr(C)]
struct Attachment {
    mutator: heap::Mutator,
    index: usize,
    // Used only by GC debug logging. Keep it out of the scan table.
    id: usize,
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
    attachment: *mut Attachment,
    local_refs: *mut external::Chain,
    globals: *mut globals::Pending,
}

const _: () = assert!(size_of::<Thread>() == 56 && size_of::<TlsRoots>() == 16);
const _: () = assert!(align_of::<Attachment>() == align_of::<usize>());

impl Thread {
    #[inline]
    unsafe fn capture(
        &self,
        snapshot: &mut ThreadRoots,
        all: &external::Chain,
    ) -> ThreadRootCounts {
        external::Kotlin_Rust_rcPublish(all, &mut *self.local_refs);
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
        (*thread.attachment).index = self.len;
        self.data.add(self.len).write(thread);
        self.len += 1;
    }

    unsafe fn remove(&mut self, attachment: *mut Attachment) {
        // Move at most one descriptor. The actual thread data stays pinned.
        let index = (*attachment).index;
        if index >= self.len || (*self.data.add(index)).attachment != attachment {
            abort();
        }
        self.len -= 1;
        if self.len == 0 {
            free(self.data.cast());
            *self = Self::new();
        } else if index != self.len {
            let moved = self.data.add(self.len).read();
            (*moved.attachment).index = index;
            self.data.add(index).write(moved);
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

    unsafe fn attach(
        &'static self,
        bytes: usize,
        id: usize,
        heap: *const heap::Heap,
        init: impl FnOnce(*mut u8, *mut heap::Mutator) -> Thread,
    ) -> *mut u8 {
        if bytes > isize::MAX as usize - size_of::<Attachment>() {
            abort();
        }
        let attachment = malloc(size_of::<Attachment>() + bytes).cast::<Attachment>();
        if attachment.is_null() {
            abort();
        }
        let node = attachment.add(1).cast();
        // Initialization creates an empty, native mutator. Keep its private
        // allocations outside the lock and publish only the complete node.
        let mutator = &raw mut (*attachment).mutator;
        mutator.write(heap::Mutator::new(heap));
        (*attachment).id = id;
        let mut thread = init(node, mutator);
        thread.attachment = attachment;
        self.with(|table| table.register(thread));
        node
    }

    unsafe fn detach(&'static self, node: *mut u8, destroy: impl FnOnce(*mut u8)) {
        // The caller can be a TLS destructor. Recover ownership exclusively
        // from the supplied handle, without consulting the current thread.
        let attachment = node.cast::<Attachment>().sub(1);
        self.with(|table| {
            table.remove(attachment);
            heap::handoff_mutator(&(*attachment).mutator);
            destroy(node);
        });
        free(attachment.cast());
    }
}

static REGISTRY: Registry = Registry::new();

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_registerThread(
    bytes: usize,
    id: usize,
    heap: *const heap::Heap,
) -> *mut u8 {
    REGISTRY.attach(bytes, id, heap, |node, mutator| {
        let mut descriptor = core::mem::MaybeUninit::<Thread>::uninit();
        Kotlin_Rust_constructThread(node, id, mutator.cast(), descriptor.as_mut_ptr().cast());
        descriptor.assume_init()
    })
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unregisterThread(node: *mut u8) {
    REGISTRY.detach(node, |node| Kotlin_Rust_destroyThread(node));
}

// The C++ iterator holds this lock for the entire borrow, including
// dereferences in the memory dumper and the shared aggressive scheduler.
#[no_mangle]
extern "C" fn Kotlin_Rust_lockThreads() {
    REGISTRY.lock.lock_raw();
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unlockThreads() {
    REGISTRY.lock.unlock_raw();
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_threadCount() -> usize {
    (*REGISTRY.table.get()).len
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_threadAt(index: usize) -> *mut u8 {
    let table = &*REGISTRY.table.get();
    table.entries().get_unchecked(index).thread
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
    epoch: i64,
    global_refs: &external::Chain,
    suspended: impl FnOnce(),
) {
    REGISTRY.with(|table| {
        table.wait(ptr::null_mut());
        suspended();
        let debug = stats::debug_enabled();
        for entry in table.entries() {
            globals::Kotlin_Rust_publishGlobals(&mut *entry.globals);
            let counts = entry.capture(snapshot, global_refs);
            if debug {
                stats::log_thread_roots(epoch, (*entry.attachment).id, counts.stack, counts.tls);
            }
        }
    });
}

pub(in super::super) unsafe fn reset_mutators(wait: bool, before_reset: impl FnOnce()) {
    // After this point a departing thread has no cached pages to hand
    // off. A thread that registers before resume starts with empty caches.
    REGISTRY.with(|table| {
        if wait {
            table.wait(ptr::null_mut());
        }
        before_reset();
        for entry in table.entries() {
            heap::reset_mutator(&mut (*entry.attachment).mutator);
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
    use std::{
        sync::{Barrier, Mutex},
        thread,
        vec::Vec,
    };

    // The exported C++ iterator and the collector share a single registry.
    static TEST_LOCK: Mutex<()> = Mutex::new(());

    extern "C" fn ignore(_: usize) {}

    #[test]
    fn registrations_grow_and_middle_removals_leave_dense_coverage() {
        let _guard = TEST_LOCK.lock().unwrap();
        let mut nodes = Vec::new();
        unsafe {
            let heap = heap::create(ignore);
            for id in 0..91u8 {
                nodes.push(REGISTRY.attach(1, 0, heap, |node, _| {
                    node.write(id);
                    Thread {
                        thread: node,
                        ..Thread::default()
                    }
                }));
            }
            for (id, node) in nodes.iter_mut().enumerate().step_by(2) {
                REGISTRY.detach(*node, |p| assert_eq!(p.read(), id as u8));
                *node = ptr::null_mut();
            }
            Kotlin_Rust_lockThreads();
            let mut ids: Vec<_> = (0..Kotlin_Rust_threadCount())
                .map(|index| Kotlin_Rust_threadAt(index).read())
                .collect();
            Kotlin_Rust_unlockThreads();
            ids.sort_unstable();
            assert_eq!(ids, (1..91u8).step_by(2).collect::<Vec<_>>());
            for (id, node) in nodes.iter_mut().enumerate().step_by(2) {
                *node = REGISTRY.attach(1, 0, heap, |p, _| {
                    p.write(id as u8);
                    Thread {
                        thread: p,
                        ..Thread::default()
                    }
                });
            }
            for (id, node) in nodes.into_iter().enumerate() {
                REGISTRY.detach(node, |p| assert_eq!(p.read(), id as u8));
            }
            heap::destroy(heap);
        }
        REGISTRY.with(|table| assert_eq!((table.len, table.capacity), (0, 0)));
    }

    #[test]
    fn wait_skips_the_requester_and_synchronizes_with_the_mutator() {
        static REGISTRY: Registry = Registry::new();
        let requester_state = AtomicI32::new(0);
        let state = AtomicI32::new(0);
        let root = AtomicUsize::new(0);
        unsafe {
            let heap = heap::create(ignore);
            let requester = REGISTRY.attach(1, 0, heap, |thread, _| Thread {
                thread,
                state: &requester_state,
                ..Thread::default()
            });
            let mutator = REGISTRY.attach(1, 0, heap, |thread, _| Thread {
                thread,
                state: &state,
                ..Thread::default()
            });
            thread::scope(|scope| {
                scope.spawn(|| {
                    root.store(42, Relaxed);
                    state.store(1, Release);
                });
                REGISTRY.with(|table| table.wait(requester));
                assert_eq!(root.load(Relaxed), 42);
            });
            REGISTRY.detach(requester, |_| {});
            REGISTRY.detach(mutator, |_| {});
            heap::destroy(heap);
        }
    }

    #[test]
    fn embedded_cache_stays_pinned_across_compaction_and_hands_off_to_standalone() {
        static REGISTRY: Registry = Registry::new();
        unsafe {
            let heap = heap::create(ignore);
            let first = REGISTRY.attach(1, 0, heap, |_, _| Thread::default());
            let mut cache = ptr::null_mut();
            let second = REGISTRY.attach(1, 0, heap, |_, mutator| {
                cache = mutator;
                Thread::default()
            });
            let start = heap::allocate(&mut *cache, 32, false);
            REGISTRY.detach(first, |_| {});
            assert_eq!(heap::allocate(&mut *cache, 32, false), start.add(32));
            REGISTRY.detach(second, |_| {});
            let standalone = heap::create_mutator(heap);
            assert_eq!(heap::allocate(&mut *standalone, 32, false), start.add(64));
            heap::destroy_mutator(standalone);
            heap::destroy(heap);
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
            ..Thread::default()
        };
        let mut snapshot = ThreadRoots::new();
        unsafe {
            assert_eq!(descriptor.capture(&mut snapshot, &all).tls, 0);
            top.set(ptr::from_mut(&mut frame).cast());
            tls.set(TlsRoots {
                data: slots.as_ptr(),
                len: slots.len(),
            });
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (1, 1));
            top.set(ptr::null());
            tls.set(TlsRoots::default());
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn snapshot_boundary_runs_after_suspension_and_before_scanning() {
        let _guard = TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(0);
        let top = ptr::null();
        let tls = Cell::new(TlsRoots::default());
        let mut local = external::Chain::default();
        let all = external::Chain::default();
        let mut globals = globals::Pending::default();
        let descriptor = Thread {
            state: &state,
            frame: &top,
            tls: tls.as_ptr(),
            local_refs: &mut local,
            globals: &mut globals,
            ..Thread::default()
        };
        let mut object = [ptr::null_mut::<u8>(); 2];
        let slot: KRef = object.as_mut_ptr().wrapping_add(1).cast();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let heap = heap::create(ignore);
            let node = REGISTRY.attach(1, 0, heap, |thread, _| Thread {
                thread,
                ..descriptor
            });
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                wait_and_capture(&mut snapshot, 1, &all, || {
                    assert_eq!(state.load(Relaxed), 1);
                    tls.set(TlsRoots {
                        data: &slot,
                        len: 1,
                    });
                });
            });
            REGISTRY.detach(node, |_| {});
            heap::destroy(heap);
            assert_eq!(snapshot.counts.tls, 1);
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn sweep_boundary_pins_threads_through_cache_reset() {
        let _guard = TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(0);
        unsafe {
            let heap = heap::create(ignore);
            let node = REGISTRY.attach(1, 0, heap, |thread, _| Thread {
                thread,
                state: &state,
                ..Thread::default()
            });
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                reset_mutators(true, || {
                    assert_eq!(state.load(Relaxed), 1);
                    assert!(REGISTRY.lock.try_lock().is_none());
                });
            });
            // A fallback that suspended during marking already owns the pause.
            reset_mutators(false, || assert!(REGISTRY.lock.try_lock().is_none()));
            REGISTRY.detach(node, |_| {});
            heap::destroy(heap);
        }
    }

    #[test]
    fn a_departing_thread_finishes_handing_off_pages_before_reset() {
        static REGISTRY: Registry = Registry::new();
        let removing = Barrier::new(2);
        let handed_off = AtomicBool::new(false);
        thread::scope(|scope| {
            scope.spawn(|| unsafe {
                let heap = heap::create(ignore);
                let node = REGISTRY.attach(1, 0, heap, |thread, _| Thread {
                    thread,
                    ..Thread::default()
                });
                REGISTRY.detach(node, |_| {
                    removing.wait();
                    thread::yield_now();
                    handed_off.store(true, Relaxed);
                });
                heap::destroy(heap);
            });
            removing.wait();
            REGISTRY.with(|table| {
                assert!(table.entries().is_empty());
                assert!(handed_off.load(Relaxed));
            });
        });
    }
}
