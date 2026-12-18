/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Capture thread roots while the world is suspended. Only untagged heap
//! pointers may outlive this pause. Marking those pointers can wait until
//! mutators have resumed, when the deletion barrier protects their edges.

use super::{claim, concurrent, link, MarkStack, END, TAG_MASK};
use crate::{external, memory::Frame, KRef, TypeInfo};
use core::mem::{size_of, MaybeUninit};
use core::sync::atomic::{AtomicPtr, Ordering};

pub(super) const FRAME_WORDS: usize = size_of::<Frame>() / size_of::<KRef>();
// Bound scratch space on the collector thread. Overflow uses the ordinary
// intrusive stack, so deep call chains never allocate while suspended.
pub(super) const CAPACITY: usize = 512;

#[derive(Clone, Copy, Default)]
#[repr(C)]
pub(super) struct ThreadRootCounts {
    pub(super) stack: u64,
    pub(super) tls: u64,
}

pub(super) struct ThreadRoots {
    deferred: [MaybeUninit<KRef>; CAPACITY],
    len: usize,
    work: MarkStack,
    counts: ThreadRootCounts,
    #[cfg(not(test))]
    handle: *mut u8,
}

#[cfg(not(test))]
extern "C" {
    fn Kotlin_rust_gc_scanThreads(snapshot: *mut u8, handle: *mut u8);
    fn Kotlin_rust_gc_reportThreadRoots(handle: *mut u8, counts: ThreadRootCounts);
}

impl ThreadRoots {
    #[inline]
    pub(super) fn new() -> Self {
        Self {
            deferred: [MaybeUninit::uninit(); CAPACITY],
            len: 0,
            work: MarkStack::new(END),
            counts: ThreadRootCounts::default(),
            #[cfg(not(test))]
            handle: core::ptr::null_mut(),
        }
    }

    #[cfg(not(test))]
    #[inline]
    pub(super) unsafe fn capture(&mut self, handle: *mut u8) {
        self.handle = handle;
        Kotlin_rust_gc_scanThreads(core::ptr::from_mut(self).cast(), handle);
    }

    // Count nonempty slots, even if several refer to the same object.
    #[inline(always)]
    unsafe fn scan(&mut self, slots: *const KRef, count: usize) -> u64 {
        let mut roots = 0;
        let mut len = self.len;
        for i in 0..count {
            let object = slots.add(i).read();
            if object.addr() <= 1 {
                continue;
            }
            roots += 1;
            let meta = (&*object.cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
            if meta.addr() & TAG_MASK != 0 {
                // A stack object and its fields can disappear as soon as the
                // mutator resumes. Never save a pointer to a tagged object.
                trace_tagged(&mut self.work, object, meta);
            } else if concurrent::concurrent() && len < CAPACITY {
                self.deferred.get_unchecked_mut(len).write(object);
                len += 1;
            } else {
                // No competing publishers until the first resumption.
                let word = link(object);
                if word.load(Ordering::Relaxed).is_null() {
                    word.store(self.work.head, Ordering::Relaxed);
                    self.work.head = object;
                }
            }
        }
        self.len = len;
        roots
    }

    // Run before closing the mark phase. Mutators may already have published
    // some of the same objects, so the deferred path must claim each link.
    #[inline]
    pub(super) unsafe fn enqueue(&mut self) -> KRef {
        #[cfg(not(test))]
        Kotlin_rust_gc_reportThreadRoots(self.handle, self.counts);
        for slot in self.deferred.get_unchecked(..self.len) {
            let object = slot.assume_init();
            let word = link(object);
            if word.load(Ordering::Relaxed).is_null() && claim(word, self.work.head) {
                self.work.head = object;
            }
        }
        self.work.head
    }
}

#[no_mangle]
pub(super) unsafe extern "C" fn Kotlin_rust_gc_scanThread(
    snapshot: &mut ThreadRoots,
    mut frame: *const Frame,
    tls: *const KRef,
    tls_size: usize,
) -> ThreadRootCounts {
    let mut stack = 0;
    while !frame.is_null() {
        // FrameOverlay::count includes the overlay itself. Parameter slots
        // are already rooted by the caller and can contain stale references.
        let first = FRAME_WORDS + (*frame).parameters as usize;
        let count = (*frame).count as usize;
        if first < count {
            stack += snapshot.scan(frame.cast::<KRef>().add(first), count - first);
        }
        frame = (*frame).previous;
    }
    let tls = snapshot.scan(tls, tls_size);
    snapshot.counts.stack += stack;
    snapshot.counts.tls += tls;
    ThreadRootCounts { stack, tls }
}

// Keep RTTI and field traversal out of the hot loop over shadow stack slots.
#[inline(never)]
unsafe fn trace_tagged(work: &mut MarkStack, object: KRef, meta: KRef) {
    let untagged = meta.map_addr(|addr| addr & !TAG_MASK);
    let info = untagged.cast::<*const TypeInfo>().read();
    work.trace(object, info, None);
}

extern "C" {
    fn Kotlin_rust_gc_visitGlobals(handle: *mut u8, work: *mut u8);
}

pub(super) unsafe fn scan_globals(handle: *mut u8, head: KRef) -> KRef {
    let mut work = MarkStack::new(head);
    Kotlin_rust_gc_visitGlobals(handle, core::ptr::from_mut(&mut work).cast());
    work.head
}

#[inline]
unsafe fn visit_root(work: &mut MarkStack, object: KRef) -> u64 {
    if object.addr() <= 1 {
        return 0;
    }
    let meta = (&*object.cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
    if meta.addr() & TAG_MASK == 0 {
        work.enqueue_heap(object, meta, None);
    } else {
        trace_tagged(work, object, meta);
    }
    1
}

// The registry lock pins slot addresses, but mutators can still write
// their contents. Pair with their deletion barriers as in heap traversal.
#[no_mangle]
pub(super) unsafe extern "C" fn Kotlin_rust_gc_scanGlobalSlots(
    work: &mut MarkStack,
    slots: *const *mut KRef,
    count: usize,
) -> u64 {
    let mut roots = 0;
    for i in 0..count {
        let slot = slots.add(i).read();
        roots += visit_root(work, AtomicPtr::from_ptr(slot).load(Ordering::Acquire));
    }
    roots
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_scanStableRoots(
    work: &mut MarkStack,
    head: *mut u8,
    tail: *mut u8,
) -> u64 {
    let mut roots = 0;
    external::scan_roots(head, tail, |object| roots += visit_root(work, object));
    super::cycle::stable_roots_scanned();
    roots
}
