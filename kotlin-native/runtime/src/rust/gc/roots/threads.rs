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
    tls: *mut Storage,
    frame: *mut *mut Frame,
    standalone: *mut Attachment,
}

// One allocation holds the opaque C++ node and this suffix. A table swap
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
    tls: Storage,
    frame: *mut Frame,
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

// Four descriptors fit in 64 bytes. Only the state word is accessible
// on a running mutator. Load the live frame and TLS span at each pause.
#[repr(C)]
#[derive(Clone, Copy, Default)]
struct Thread {
    thread: *mut u8,
    state: *const AtomicI32,
}

const _: () = assert!(size_of::<Thread>() == 16);
const _: () = assert!(size_of::<Seed>() == 56 && core::mem::offset_of!(Seed, standalone) == 48);
const _: () = assert!(core::mem::offset_of!(Attachment, mutator) == 64);
const _: () = assert!(align_of::<Attachment>() == align_of::<usize>());

// The C++ shell sits at the start of the allocation. Its size folds to a
// constant during bitcode linking, so even the page cache is addressable
// with positive immediate offsets on AArch64. Standalone shells own a
// separate attachment and are never installed in the compiler TLS slot.
#[inline(always)]
unsafe fn attachment_of(node: *mut u8) -> *mut Attachment {
    node.add(NODE_SIZE).cast()
}

impl Thread {
    #[inline]
    unsafe fn attachment(&self) -> *mut Attachment {
        attachment_of(self.thread)
    }

    #[inline]
    unsafe fn capture(
        &self,
        snapshot: &mut ThreadRoots,
        all: &external::Chain,
    ) -> ThreadRootCounts {
        let owner = self.attachment();
        Attachment::publish(owner, all);
        let tls = &(*owner).tls;
        scan_thread(snapshot, (*owner).frame, tls.data, tls.len)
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

    unsafe fn remove(&mut self, attachment: *mut Attachment) {
        // Move at most one descriptor. The actual thread data stays pinned.
        let index = (*attachment).index;
        if index >= self.len || (*self.data.add(index)).attachment() != attachment {
            abort();
        }
        self.len -= 1;
        if self.len == 0 {
            free(self.data.cast());
            *self = Self::new();
        } else if index != self.len {
            let dest = self.data.add(index);
            ptr::copy_nonoverlapping(self.data.add(self.len), dest, 1);
            (*(*dest).attachment()).index = index;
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
    fn with<R>(&'static self, action: impl FnOnce(&mut Table) -> R) -> R {
        let _guard = self.lock.lock();
        action(unsafe { &mut *self.table.get() })
    }

    unsafe fn register(&'static self, thread: Thread) {
        self.with(|table| table.register(thread));
    }

    unsafe fn detach(&'static self, node: *mut u8, all: &external::Chain) {
        // A TLS destructor cannot rely on current-thread lookups. Recover the
        // attachment from its node and finish publication before unlocking.
        let attachment = attachment_of(node);
        self.with(|table| {
            table.remove(attachment);
            (*attachment).finish(all);
        });
        // The C++ shell remains alive until this call returns. No registry
        // reader can still be examining the root span after removal.
        release_if_needed(&mut (*attachment).tls);
    }
}

static REGISTRY: Registry = Registry::new();

unsafe fn prepare(
    standalone: bool,
    heap: *const heap::Heap,
    published: *const AtomicPtr<globals::Block>,
    seed: *mut Seed,
) -> *mut u8 {
    let bytes = if standalone { 0 } else { NODE_SIZE };
    if bytes > isize::MAX as usize - size_of::<Attachment>() {
        abort();
    }
    let node = malloc(bytes + size_of::<Attachment>());
    if node.is_null() {
        abort();
    }
    // Standalone ThreadData has its own C++ lifetime and receives its ID
    // from the caller. Only registered threads have an inline shell.
    let attachment = node.add(bytes).cast::<Attachment>();
    let id = if standalone {
        0
    } else {
        crate::platform::thread_id()
    };
    attachment.write(Attachment {
        globals: globals::Pending::new(published),
        local_refs: external::Chain::default(),
        mutator: heap::Mutator::new(heap),
        tls: Storage::default(),
        frame: ptr::null_mut(),
        index: usize::MAX,
        id,
    });
    seed.write(Seed {
        id,
        mutator: &raw mut (*attachment).mutator,
        globals: &raw mut (*attachment).globals,
        local_refs: &raw mut (*attachment).local_refs,
        tls: &raw mut (*attachment).tls,
        frame: &raw mut (*attachment).frame,
        standalone: if standalone {
            attachment
        } else {
            ptr::null_mut()
        },
    });
    node
}

#[cfg(test)]
const NODE_SIZE: usize = size_of::<usize>();

extern "C" {
    #[cfg(not(test))]
    #[link_name = "Kotlin_Rust_threadSize"]
    static NODE_SIZE: usize;
    fn Kotlin_Rust_constructThread(storage: *mut u8, seed: *const u8) -> *const AtomicI32;
    fn Kotlin_Rust_destroyThread(node: *mut u8);
    fn Kotlin_Rust_threadSlot() -> *mut *mut u8;
    fn Kotlin_Rust_checkThreadState(node: *mut u8, expected: i32);
    fn Kotlin_Rust_threadAssertion(message: *const core::ffi::c_char);
    static Kotlin_runtimeAssertsMode: i32;
}

#[inline(always)]
pub(crate) unsafe fn checked() -> bool {
    Kotlin_runtimeAssertsMode != 0
}

#[inline]
pub(crate) unsafe fn check(valid: bool, message: &core::ffi::CStr) {
    if checked() && !valid {
        Kotlin_Rust_threadAssertion(message.as_ptr());
    }
}

#[inline(always)]
unsafe fn check_state(node: *mut u8, expected: i32) {
    if checked() {
        Kotlin_Rust_checkThreadState(node, expected);
    }
}

// Only a registered node can occupy this slot. Shared bitcode still sees
// the C++ thread, while Rust addresses its own fields by constant offsets.
// Keep borrows narrower than Attachment: a pause can move the table index,
// and an interrupted allocator can retain exclusive access to its cache.
#[inline(always)]
unsafe fn current() -> *mut Attachment {
    let node = Kotlin_Rust_threadSlot().read();
    check_state(node, crate::safepoint::RUNNABLE);
    attachment_of(node)
}

#[inline(always)]
pub(crate) unsafe fn current_mutator() -> *mut heap::Mutator {
    &raw mut (*current()).mutator
}

#[inline(always)]
pub(crate) unsafe fn current_frame() -> *mut *mut Frame {
    &raw mut (*current()).frame
}

#[inline(always)]
pub(crate) unsafe fn current_tls() -> *mut Storage {
    &raw mut (*current()).tls
}

#[inline]
pub(crate) unsafe fn tls(node: *mut u8) -> *mut Storage {
    check_state(node, crate::safepoint::RUNNABLE);
    &raw mut (*attachment_of(node)).tls
}

#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn local_refs(node: *mut u8) -> *mut external::Chain {
    &raw mut (*attachment_of(node)).local_refs
}

#[no_mangle]
unsafe extern "C" fn RegisterGlobal(slot: *mut crate::KRef) {
    globals::Kotlin_Rust_addGlobal(&mut (*current()).globals, slot);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_prepareStandalone(seed: *mut Seed) {
    let global = crate::runtime::globals::get();
    prepare(true, global.heap, global.published.cast(), seed);
}

unsafe fn dispose_standalone(attachment: *mut Attachment, all: &external::Chain) {
    (*attachment).finish(all);
    release_if_needed(&mut (*attachment).tls);
    free(attachment.cast());
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_disposeStandalone(attachment: *mut Attachment) {
    dispose_standalone(attachment, &*crate::runtime::globals::get().refs);
}

// Direct registry clients (including native tests) need no POSIX runtime
// key. The regular entry point also keeps the returned state for reentry
// and late thread destruction when compiler TLS may no longer be valid.
pub(crate) unsafe fn attach() -> (*mut u8, *const AtomicI32) {
    let global = crate::runtime::globals::get();
    let slot = Kotlin_Rust_threadSlot();
    if checked() {
        check(
            slot.read().is_null(),
            c"This thread already had some data assigned to it.",
        );
    }
    let mut seed = core::mem::MaybeUninit::uninit();
    let thread = prepare(
        false,
        global.heap,
        global.published.cast(),
        seed.as_mut_ptr(),
    );
    let state = Kotlin_Rust_constructThread(thread, seed.as_ptr().cast());
    check_state(thread, crate::safepoint::NATIVE);
    REGISTRY.register(Thread { thread, state });
    slot.write(thread);
    (thread, state)
}

#[no_mangle]
unsafe extern "C" fn InitMemory() -> *mut u8 {
    attach().0
}

#[no_mangle]
pub(crate) unsafe extern "C" fn DeinitMemory(node: *mut u8) {
    // At POSIX thread exit even taking the address of compiler TLS may
    // recreate it. Explicit shutdown can clear the binding in advance.
    if !crate::runtime::Kotlin_Rust_isThreadExiting() {
        Kotlin_Rust_threadSlot().write(ptr::null_mut());
    }
    Kotlin_Rust_unregisterThread(node);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unregisterThread(node: *mut u8) {
    // A runnable thread could deadlock against a GC holding the registry
    // lock and waiting for that very thread to suspend.
    check_state(node, crate::safepoint::NATIVE);
    REGISTRY.detach(node, &*crate::runtime::globals::get().refs);
    Kotlin_Rust_destroyThread(node);
    free(node);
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

    #[repr(C, align(8))]
    struct Node {
        id: u8,
    }

    impl Registry {
        unsafe fn attach(
            &'static self,
            heap: *const heap::Heap,
            id: u8,
            mut thread: Thread,
        ) -> *mut u8 {
            let mut seed = Seed::default();
            assert_eq!(size_of::<Node>(), NODE_SIZE);
            let storage = prepare(false, heap, ptr::null(), &mut seed);
            let attachment = attachment_of(storage);
            assert_eq!(seed.id, crate::platform::thread_id());
            assert_eq!(seed.mutator, &raw mut (*attachment).mutator);
            assert!(seed.standalone.is_null());
            assert_eq!(seed.globals, &raw mut (*attachment).globals);
            assert_eq!(seed.local_refs, &raw mut (*attachment).local_refs);
            let node = storage.cast::<Node>();
            node.write(Node { id });
            assert_eq!(seed.tls, &raw mut (*attachment).tls);
            assert_eq!(seed.frame, &raw mut (*attachment).frame);
            thread.thread = storage;
            assert_eq!(thread.attachment(), attachment);
            self.register(thread);
            storage
        }

        unsafe fn release(&'static self, node: *mut u8) {
            self.detach(node, &external::Chain::default());
            free(node);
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
            let cache = &raw mut (*attachment_of(second)).mutator;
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
        let all = external::Chain::default();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let mut seed = Seed::default();
            let node = prepare(false, ptr::null(), ptr::null(), &mut seed);
            let descriptor = Thread {
                thread: node,
                ..Thread::default()
            };
            let tls = seed.tls;
            assert_eq!(descriptor.capture(&mut snapshot, &all).tls, 0);
            seed.frame.write(&raw mut frame.0);
            assert!(tls::Kotlin_RustTLS_Add(&mut *tls, ptr::dangling_mut(), 2));
            assert!(tls::commit(&mut *tls));
            (*tls).data.write(slot);
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (1, 1));
            seed.frame.write(ptr::null_mut());
            assert!(tls::clear(&mut *tls));
            let counts = descriptor.capture(&mut snapshot, &all);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            free(node);
            assert_eq!(snapshot.enqueue(), slot);
        }
    }

    #[test]
    fn snapshot_boundary_runs_after_suspension_and_before_scanning() {
        let _guard = TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(0);
        let all = external::Chain::default();
        let descriptor = Thread {
            state: &state,
            ..Thread::default()
        };
        let mut object = [ptr::null_mut::<u8>(); 2];
        let slot: KRef = object.as_mut_ptr().wrapping_add(1).cast();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let heap = heap::create(ignore);
            let node = REGISTRY.attach(heap, 0, descriptor);
            let tls = &raw mut (*attachment_of(node)).tls;
            thread::scope(|scope| {
                scope.spawn(|| state.store(1, Release));
                wait_and_capture(&mut snapshot, 1, &all, || {
                    assert_eq!(state.load(Relaxed), 1);
                    assert!(tls::Kotlin_RustTLS_Add(&mut *tls, ptr::dangling_mut(), 1));
                    assert!(tls::commit(&mut *tls));
                    (*tls).data.write(slot);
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
            let node = prepare(false, heap, &head, &mut first);
            let first_tls = first.tls;
            let key = ptr::dangling_mut();
            assert!(tls::Kotlin_RustTLS_Add(&mut *first_tls, key, 2));
            assert!(tls::commit(&mut *first_tls));
            REGISTRY.register(Thread {
                thread: node,
                state: ptr::null(),
            });
            prepare(true, heap, &head, &mut second);
            assert!(tls::Kotlin_RustTLS_Add(&mut *second.tls, key, 3));
            assert!(!second.standalone.is_null());
            globals::Kotlin_Rust_addGlobal(&mut *first.globals, &mut slots[0]);
            globals::Kotlin_Rust_addGlobal(&mut *second.globals, &mut slots[1]);
            assert!(head.load(Relaxed).is_null());
            REGISTRY.detach(node, &all);
            assert!((*first_tls).data.is_null());
            assert_eq!((*first_tls).len, 0);
            free(node);
            let published = head.load(Relaxed);
            assert!(!published.is_null());
            dispose_standalone(second.standalone, &all);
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
                free(node);
                heap::destroy(heap);
            });
            outside.wait();
            REGISTRY.with(|table| assert!(table.entries().is_empty()));
            outside.wait();
        });
    }
}
