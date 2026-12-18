/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One dense registry owns the lifetime of pinned runtime threads. The C++
//! adapter starts and ends the lifetime of the shared ABI shell outside
//! the lock. Rust prepares the mutator, registers its roots and hands off
//! pending work before a departing thread becomes invisible to the GC.

use super::super::stats;
use super::{globals, scan_thread, Frame, ThreadRootCounts, ThreadRoots};
use crate::tls::{release_if_needed, Storage};
use crate::{external, heap, safepoint::suspension::wait_for_mutator, sync::StaticMutex};
use core::cell::UnsafeCell;
use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicPtr};

extern "C" {
    fn malloc(bytes: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

#[repr(C)]
#[derive(Default)]
struct Seed {
    id: usize,
    mutator: *mut heap::Mutator,
    globals: *mut globals::Pending,
    local_refs: *mut external::Chain,
    standalone: *mut Attachment,
}

// One allocation holds this prefix and the opaque C++ node. A table swap
// can update the index of a running mutator. Keep it outside Mutator so
// that this write never aliases the allocator's exclusive reference.
#[repr(C)]
struct Attachment {
    // The first 64 bytes contain all publication state. They remain pinned
    // even if the dense table moves or grows while this thread is running.
    globals: globals::Pending,
    local_refs: external::Chain,
    id: usize,
    index: usize,
    mutator: heap::Mutator,
}

impl Attachment {
    // Borrow only the queues. The interrupted allocation path can retain
    // pointers into the mutator cache across a pause.
    unsafe fn publish(attachment: *mut Self, all: &external::Chain) {
        globals::Kotlin_Rust_publishGlobals(&mut (*attachment).globals);
        external::Kotlin_Rust_rcPublish(all, &mut (*attachment).local_refs);
    }

    unsafe fn finish(&mut self, all: &external::Chain) {
        Self::publish(self, all);
        heap::handoff_mutator(&self.mutator);
    }
}

// Two descriptors fit in 64 bytes. Only the state word is
// accessible on a running mutator. The frame pointer and TLS span can both
// change between pauses. Never retain their contents after resumption.
#[repr(C)]
#[derive(Clone, Copy, Default)]
struct Thread {
    thread: *mut u8,
    state: *const AtomicI32,
    frame: *const *const Frame,
    tls: *mut Storage,
}

const _: () = assert!(size_of::<Thread>() == 32);
const _: () = assert!(size_of::<Seed>() == 40 && core::mem::offset_of!(Seed, standalone) == 32);
const _: () = assert!(core::mem::offset_of!(Attachment, mutator) == 64);
const _: () = assert!(align_of::<Attachment>() == align_of::<usize>());

impl Thread {
    // prepareThread places the C++ thread immediately after its attachment
    // in the same allocation. Recover the prefix without a fifth table load.
    #[inline]
    unsafe fn attachment(&self) -> *mut Attachment {
        self.thread.cast::<Attachment>().sub(1)
    }

    #[inline]
    unsafe fn capture(
        &self,
        snapshot: &mut ThreadRoots,
        all: &external::Chain,
    ) -> ThreadRootCounts {
        Attachment::publish(self.attachment(), all);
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
        (*thread.attachment()).index = self.len;
        self.data.add(self.len).write(thread);
        self.len += 1;
    }

    unsafe fn remove(&mut self, attachment: *mut Attachment) -> *mut Storage {
        // Move at most one descriptor. The actual thread data stays pinned.
        let index = (*attachment).index;
        if index >= self.len || (*self.data.add(index)).attachment() != attachment {
            abort();
        }
        let tls = (*self.data.add(index)).tls;
        self.len -= 1;
        if self.len == 0 {
            free(self.data.cast());
            *self = Self::new();
        } else if index != self.len {
            let dest = self.data.add(index);
            ptr::copy_nonoverlapping(self.data.add(self.len), dest, 1);
            (*(*dest).attachment()).index = index;
        }
        tls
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
    fn with<R>(&'static self, action: impl FnOnce(&mut Table) -> R) -> R {
        let _guard = self.lock.lock();
        action(unsafe { &mut *self.table.get() })
    }

    unsafe fn register(&'static self, thread: Thread) {
        #[cfg(not(test))]
        crate::runtime::on_attach(
            thread.thread,
            thread.state,
            thread.tls,
            &raw mut (*thread.attachment()).local_refs,
        );
        self.with(|table| table.register(thread));
    }

    unsafe fn detach(&'static self, node: *mut u8, all: &external::Chain) {
        // A TLS destructor cannot rely on current-thread lookups. Recover the
        // attachment from its node and finish publication before unlocking.
        let attachment = node.cast::<Attachment>().sub(1);
        let tls = self.with(|table| {
            let tls = table.remove(attachment);
            (*attachment).finish(all);
            tls
        });
        // The C++ shell remains alive until this call returns. No registry
        // reader can still be examining the root span after removal.
        release_if_needed(&mut *tls);
    }
}

static REGISTRY: Registry = Registry::new();

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_prepareThread(
    bytes: usize,
    heap: *const heap::Heap,
    published: *const AtomicPtr<globals::Block>,
    seed: *mut Seed,
) -> *mut u8 {
    if bytes > isize::MAX as usize - size_of::<Attachment>() {
        abort();
    }
    let attachment = malloc(size_of::<Attachment>() + bytes).cast::<Attachment>();
    if attachment.is_null() {
        abort();
    }
    // Standalone ThreadData has its own C++ lifetime and receives its ID
    // from the caller. Only registered threads have an appended shell.
    let standalone = bytes == 0;
    let id = if standalone {
        0
    } else {
        crate::platform::thread_id()
    };
    attachment.write(Attachment {
        globals: globals::Pending::new(published),
        local_refs: external::Chain::default(),
        mutator: heap::Mutator::new(heap),
        index: usize::MAX,
        id,
    });
    seed.write(Seed {
        id,
        mutator: &raw mut (*attachment).mutator,
        globals: &raw mut (*attachment).globals,
        local_refs: &raw mut (*attachment).local_refs,
        standalone: if standalone {
            attachment
        } else {
            ptr::null_mut()
        },
    });
    attachment.add(1).cast()
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_disposeStandalone(
    attachment: *mut Attachment,
    all: &external::Chain,
    tls: &mut Storage,
) {
    (*attachment).finish(all);
    release_if_needed(tls);
    free(attachment.cast());
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_registerThread(
    thread: *mut u8,
    state: *const AtomicI32,
    frame: *const *const Frame,
    tls: *mut Storage,
) {
    REGISTRY.register(Thread {
        thread,
        state,
        frame,
        tls,
    });
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unregisterThread(node: *mut u8, all: &external::Chain) {
    REGISTRY.detach(node, all);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_reclaimThread(node: *mut u8) {
    // No registry reader can reach the allocation after detach. The owner
    // releases it once the C++ views have ended their lifetimes.
    free(node.cast::<Attachment>().sub(1).cast());
}

// The C++ iterator holds this lock for the entire borrow, including
// dereferences in the memory dumper and registry tests.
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
// A single acquisition keeps membership stable and avoids contending twice
// with a concurrent publication or cache handoff.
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
            let counts = entry.capture(snapshot, global_refs);
            if debug {
                stats::log_thread_roots(epoch, (*entry.attachment()).id, counts.stack, counts.tls);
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
            heap::reset_mutator(&mut (*entry.attachment()).mutator);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{tls, KRef};
    use core::cell::Cell;
    use core::sync::atomic::{
        AtomicUsize,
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

    #[repr(C)]
    struct Node {
        id: u8,
        tls: Storage,
    }

    impl Registry {
        unsafe fn attach(
            &'static self,
            heap: *const heap::Heap,
            id: u8,
            mut thread: Thread,
        ) -> *mut u8 {
            let mut seed = Seed::default();
            let storage =
                Kotlin_Rust_prepareThread(size_of::<Node>(), heap, ptr::null(), &mut seed);
            let attachment = storage.cast::<Attachment>().sub(1);
            assert_eq!(seed.id, crate::platform::thread_id());
            assert_eq!(seed.mutator, &raw mut (*attachment).mutator);
            assert!(seed.standalone.is_null());
            assert_eq!(seed.globals, &raw mut (*attachment).globals);
            assert_eq!(seed.local_refs, &raw mut (*attachment).local_refs);
            let node = storage.cast::<Node>();
            node.write(Node {
                id,
                tls: Storage::default(),
            });
            if thread.tls.is_null() {
                thread.tls = &raw mut (*node).tls;
            }
            thread.thread = storage;
            assert_eq!(thread.attachment(), attachment);
            self.register(thread);
            storage
        }

        unsafe fn release(&'static self, node: *mut u8) {
            self.detach(node, &external::Chain::default());
            Kotlin_Rust_reclaimThread(node);
        }
    }

    #[test]
    fn registrations_grow_and_middle_removals_leave_dense_coverage() {
        let _guard = TEST_LOCK.lock().unwrap();
        let mut nodes = Vec::new();
        unsafe {
            let heap = heap::create(ignore);
            for id in 0..91u8 {
                nodes.push(REGISTRY.attach(heap, id, Thread::default()));
            }
            for (id, node) in nodes.iter_mut().enumerate().step_by(2) {
                assert_eq!(node.read(), id as u8);
                REGISTRY.release(*node);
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
                *node = REGISTRY.attach(heap, id as u8, Thread::default());
            }
            for (id, node) in nodes.into_iter().enumerate() {
                assert_eq!(node.read(), id as u8);
                REGISTRY.release(node);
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
            let requester = REGISTRY.attach(
                heap,
                0,
                Thread {
                    state: &requester_state,
                    ..Thread::default()
                },
            );
            let mutator = REGISTRY.attach(
                heap,
                0,
                Thread {
                    state: &state,
                    ..Thread::default()
                },
            );
            thread::scope(|scope| {
                scope.spawn(|| {
                    root.store(42, Relaxed);
                    state.store(1, Release);
                });
                REGISTRY.with(|table| table.wait(requester));
                assert_eq!(root.load(Relaxed), 42);
            });
            REGISTRY.release(requester);
            REGISTRY.release(mutator);
            heap::destroy(heap);
        }
    }

    #[test]
    fn embedded_cache_stays_pinned_across_compaction_and_hands_off_to_standalone() {
        static REGISTRY: Registry = Registry::new();
        unsafe {
            let heap = heap::create(ignore);
            let first = REGISTRY.attach(heap, 0, Thread::default());
            let second = REGISTRY.attach(heap, 1, Thread::default());
            let cache = &raw mut (*second.cast::<Attachment>().sub(1)).mutator;
            let start = heap::allocate(&mut *cache, 32, false);
            REGISTRY.release(first);
            assert_eq!(heap::allocate(&mut *cache, 32, false), start.add(32));
            REGISTRY.release(second);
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
        let mut frame = TestFrame(
            Frame {
                previous: ptr::null_mut(),
                parameters: 0,
                count: (super::super::FRAME_WORDS + 1) as i32,
            },
            slot,
        );
        let top = Cell::new(ptr::null());
        let tls = Cell::new(Storage::default());
        let all = external::Chain::default();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let mut seed = Seed::default();
            let node = Kotlin_Rust_prepareThread(1, ptr::null(), ptr::null(), &mut seed);
            let descriptor = Thread {
                thread: node,
                frame: top.as_ptr(),
                tls: tls.as_ptr(),
                ..Thread::default()
            };
            assert_eq!(descriptor.capture(&mut snapshot, &all).tls, 0);
            top.set(ptr::from_mut(&mut frame).cast());
            assert!(tls::Kotlin_RustTLS_Add(
                &mut *tls.as_ptr(),
                ptr::dangling_mut(),
                2
            ));
            assert!(tls::commit(&mut *tls.as_ptr()));
            (*tls.as_ptr()).data.write(slot);
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (1, 1));
            top.set(ptr::null());
            assert!(tls::clear(&mut *tls.as_ptr()));
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            Kotlin_Rust_reclaimThread(node);
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn snapshot_boundary_runs_after_suspension_and_before_scanning() {
        let _guard = TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(0);
        let top = ptr::null();
        let tls = Cell::new(Storage::default());
        let all = external::Chain::default();
        let descriptor = Thread {
            state: &state,
            frame: &top,
            tls: tls.as_ptr(),
            ..Thread::default()
        };
        let mut object = [ptr::null_mut::<u8>(); 2];
        let slot: KRef = object.as_mut_ptr().wrapping_add(1).cast();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let heap = heap::create(ignore);
            let node = REGISTRY.attach(heap, 0, descriptor);
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                wait_and_capture(&mut snapshot, 1, &all, || {
                    assert_eq!(state.load(Relaxed), 1);
                    (*tls.as_ptr()).data = ptr::from_ref(&slot).cast_mut();
                    (*tls.as_ptr()).len = 1;
                });
            });
            REGISTRY.release(node);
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
            let node = REGISTRY.attach(
                heap,
                0,
                Thread {
                    state: &state,
                    ..Thread::default()
                },
            );
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                reset_mutators(true, || {
                    assert_eq!(state.load(Relaxed), 1);
                    assert!(REGISTRY.lock.try_lock().is_none());
                });
            });
            // A fallback that suspended during marking already owns the pause.
            reset_mutators(false, || assert!(REGISTRY.lock.try_lock().is_none()));
            REGISTRY.release(node);
            heap::destroy(heap);
        }
    }

    #[test]
    fn detach_publishes_pending_globals_and_leaves_other_threads_private() {
        let _guard = TEST_LOCK.lock().unwrap();
        let head = AtomicPtr::new(ptr::null_mut());
        let mut first = Seed::default();
        let mut second = Seed::default();
        let mut slots = [ptr::null_mut(); 2];
        let all = external::Chain::default();
        unsafe {
            let heap = heap::create(ignore);
            let node = Kotlin_Rust_prepareThread(1, heap, &head, &mut first);
            let mut first_tls = Storage::default();
            let mut second_tls = Storage::default();
            let key = ptr::dangling_mut();
            assert!(tls::Kotlin_RustTLS_Add(&mut first_tls, key, 2));
            assert!(tls::commit(&mut first_tls));
            assert!(tls::Kotlin_RustTLS_Add(&mut second_tls, key, 3));
            Kotlin_Rust_registerThread(node, ptr::null(), ptr::null(), &mut first_tls);
            Kotlin_Rust_prepareThread(0, heap, &head, &mut second);
            assert!(!second.standalone.is_null());
            globals::Kotlin_Rust_addGlobal(&mut *first.globals, &mut slots[0]);
            globals::Kotlin_Rust_addGlobal(&mut *second.globals, &mut slots[1]);
            assert!(head.load(Relaxed).is_null());
            Kotlin_Rust_unregisterThread(node, &all);
            assert!(first_tls.data.is_null());
            assert_eq!(first_tls.len, 0);
            Kotlin_Rust_reclaimThread(node);
            let published = head.load(Relaxed);
            assert!(!published.is_null());
            Kotlin_Rust_disposeStandalone(second.standalone, &all, &mut second_tls);
            assert!(!tls::commit(&mut second_tls));
            assert_ne!(head.load(Relaxed), published);
            globals::Kotlin_Rust_freeGlobals(head.load(Relaxed));
            heap::destroy(heap);
        }
    }

    #[test]
    fn departing_thread_can_destroy_its_shell_without_blocking_a_pause() {
        static REGISTRY: Registry = Registry::new();
        let outside = Barrier::new(2);
        thread::scope(|scope| {
            scope.spawn(|| unsafe {
                let heap = heap::create(ignore);
                let node = REGISTRY.attach(heap, 42, Thread::default());
                REGISTRY.detach(node, &external::Chain::default());
                outside.wait();
                outside.wait();
                assert_eq!(node.read(), 42);
                Kotlin_Rust_reclaimThread(node);
                heap::destroy(heap);
            });
            outside.wait();
            REGISTRY.with(|table| assert!(table.entries().is_empty()));
            outside.wait();
        });
    }
}
