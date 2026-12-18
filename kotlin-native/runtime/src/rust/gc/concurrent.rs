/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Snapshot-at-the-beginning barriers. The marker owns its local stack. Each
//! mutator publishes newly discovered objects directly, so no queue or counter
//! belongs to a thread that might register or detach during the collection.

use super::{link, KRef, MarkStack, ALLOCATED, END, SCANNED_ARRAY, TAG_MASK};
use core::ptr;
use core::sync::atomic::{fence, AtomicPtr, AtomicUsize, Ordering::*};

#[cfg(test)]
#[path = "properties.rs"]
pub(crate) mod properties;

#[cfg(not(test))]
extern "C" {
    static Kotlin_Rust_concurrentMark: bool;
}

#[inline(always)]
pub(crate) fn concurrent() -> bool {
    #[cfg(test)]
    {
        true
    }
    #[cfg(not(test))]
    unsafe {
        Kotlin_Rust_concurrentMark
    }
}

// The low bits are the phase. Each producer adds one unit to the same word,
// so closing admission and testing for outstanding producers are indivisible.
const OFF: usize = 0;
const MARK: usize = 1;
const WEAK: usize = 2;
const CLOSING: usize = 3;
const PRODUCER: usize = 4;
const MASK: usize = PRODUCER - 1;
static CYCLE: Cycle = Cycle::new();

struct Cycle {
    phase: AtomicUsize,
    published: AtomicPtr<u8>,
}

pub(super) struct MarkResult {
    pub(super) marked: u64,
    pub(super) suspended: bool,
    pub(super) closed: bool,
}

impl Cycle {
    const fn new() -> Self {
        Self {
            phase: AtomicUsize::new(OFF),
            published: AtomicPtr::new(END),
        }
    }

    fn begin(&self) {
        self.phase.store(MARK, Release);
    }

    // CLOSING can still reopen. A slow-path producer must recheck admission.
    #[inline]
    fn marking(&self) -> bool {
        self.phase.load(Acquire) & MARK != 0
    }

    fn enter(&self) -> Option<Producer<'_>> {
        let mut state = self.phase.load(Acquire);
        loop {
            match state & MASK {
                MARK => match self.phase.compare_exchange_weak(
                    state,
                    state + PRODUCER,
                    Acquire,
                    Acquire,
                ) {
                    Ok(_) => return Some(Producer(self)),
                    Err(actual) => state = actual,
                },
                CLOSING => {
                    // The marker only checks one pointer while admission is closed.
                    core::hint::spin_loop();
                    state = self.phase.load(Acquire);
                }
                _ => return None,
            }
        }
    }

    // Called before overwriting a reference in the runnable state. A marked
    // object is already owned by the marker or an admitted producer.
    #[inline]
    unsafe fn remember(&self, old: KRef) {
        if heap_object(old) && link(old).load(Acquire).is_null() {
            self.publish_one(old);
        }
    }

    #[inline(never)]
    unsafe extern "C" fn publish_one(&self, old: KRef) {
        if let Some(producer) = self.enter() {
            producer.publish(old);
        }
    }

    // Scan the destination before an overlapping copy changes it. Delay
    // admission until the first white object and publish one intrusive list
    // per batch. A bounded batch lets the marker close between large chunks.
    unsafe extern "C" fn remember_range(&self, array: KRef, slots: *mut KRef, count: usize) {
        // A queued array still needs its snapshot. A completed scan already
        // owns those edges, and a black allocation had none at the snapshot.
        if heap_object(array) && matches!(link(array).load(Acquire), SCANNED_ARRAY | ALLOCATED) {
            return;
        }
        let mut start = 0;
        while start < count {
            let end = (start + 128).min(count);
            while start < end {
                let old = AtomicPtr::from_ptr(slots.add(start)).load(Acquire);
                start += 1;
                if !heap_object(old) || !link(old).load(Acquire).is_null() {
                    continue;
                }
                let Some(producer) = self.enter() else { return };
                let tail = link(old);
                if !super::claim(tail, END) {
                    continue;
                }
                let mut first = old;
                while start < end {
                    let object = AtomicPtr::from_ptr(slots.add(start)).load(Acquire);
                    start += 1;
                    if heap_object(object) {
                        let next = link(object);
                        if next.load(Acquire).is_null() && super::claim(next, first) {
                            first = object;
                        }
                    }
                }
                let head = self.published.load(Relaxed);
                tail.store(head, Release);
                producer.splice(first, tail, head);
            }
        }
    }

    unsafe fn weak_read(&self, object: KRef) -> KRef {
        // The slot was loaded in runnable state. Even if the weak sweep clears it
        // concurrently, reclamation cannot begin until this thread suspends.
        if self.phase.load(Acquire) == OFF
            || !heap_object(object)
            || !link(object).load(Relaxed).is_null()
        {
            return object;
        }
        if let Some(producer) = self.enter() {
            producer.publish(object);
        } else if link(object).load(Relaxed).is_null() {
            return ptr::null_mut();
        }
        object
    }

    unsafe fn on_allocation(&self, object: KRef) {
        // New objects have no edges at snapshot time. Color them black before
        // publication, including throughout concurrent weak processing.
        if self.phase.load(Acquire) != OFF {
            link(object).store(ALLOCATED, Relaxed);
        }
    }

    unsafe fn drain(&self) -> u64 {
        // One finite batch per iteration, even if mutators keep publishing.
        MarkStack::new(self.published.swap(END, Acquire)).drain()
    }

    unsafe fn mark(&self, roots: KRef, attempts: u32, suspend: impl FnOnce()) -> MarkResult {
        let mut marked = MarkStack::new(roots).drain();
        for _ in 0..attempts {
            marked += self.drain();
            if self.try_close() {
                return MarkResult {
                    marked,
                    suspended: false,
                    closed: true,
                };
            }
        }
        // A producer can still own an unpublished link. Suspension waits for
        // it to exit the barrier, so one last drain must reach a fixed point.
        suspend();
        marked += self.drain();
        MarkResult {
            marked,
            suspended: true,
            closed: self.try_close(),
        }
    }

    fn try_close(&self) -> bool {
        if self
            .phase
            .compare_exchange(MARK, CLOSING, AcqRel, Relaxed)
            .is_err()
        {
            return false;
        }
        // Acquire pairs with producers leaving after publication. No new producer
        // can publish between this empty check and the switch to marked-only reads.
        let empty = self.published.load(Acquire) == END;
        self.phase.store(if empty { WEAK } else { MARK }, Release);
        empty
    }

    fn end(&self) {
        // Suspend all mutators before detaching the heap and disabling barriers.
        self.phase.store(OFF, Release);
    }
}

struct Producer<'a>(&'a Cycle);

impl Producer<'_> {
    unsafe fn publish(&self, object: KRef) {
        let next = link(object);
        let head = self.0.published.load(Relaxed);
        if next
            .compare_exchange(ptr::null_mut(), head, Release, Relaxed)
            .is_err()
        {
            return;
        }
        self.splice(object, next, head);
    }

    #[inline(always)]
    fn splice(&self, first: KRef, tail: &AtomicPtr<u8>, mut head: KRef) {
        // We own the links until the release CAS. Other visitors can observe
        // that it is non-null, but only the consumer will follow it.
        loop {
            match self
                .0
                .published
                .compare_exchange_weak(head, first, Release, Relaxed)
            {
                Ok(_) => return,
                Err(actual) => {
                    head = actual;
                    tail.store(head, Release);
                }
            }
        }
    }
}

impl Drop for Producer<'_> {
    fn drop(&mut self) {
        self.0.phase.fetch_sub(PRODUCER, Release);
    }
}

#[inline]
unsafe fn heap_object(object: KRef) -> bool {
    object.addr() > 1 && (*object.cast::<AtomicPtr<u8>>()).load(Acquire).addr() & TAG_MASK == 0
}

#[inline(always)]
pub(crate) fn marking() -> bool {
    concurrent() && CYCLE.marking()
}

#[inline]
pub(crate) unsafe fn remember(old: KRef) {
    CYCLE.remember(old);
}

#[inline(always)]
pub(crate) unsafe fn remember_range(array: KRef, slots: *mut KRef, count: usize) {
    if marking() {
        CYCLE.remember_range(array, slots, count);
        // One fence orders the snapshot before all subsequent relaxed stores.
        fence(Release);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_beforeStore(slot: *mut KRef) {
    if marking() {
        remember(AtomicPtr::from_ptr(slot).load(Acquire));
        // The C++ caller may use a relaxed field store.
        fence(Release);
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_rust_gc_weakRead(object: KRef) -> KRef {
    CYCLE.weak_read(object)
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_rust_gc_onAllocation(object: KRef) {
    CYCLE.on_allocation(object);
}

pub(super) fn begin() {
    CYCLE.begin();
}

extern "C" {
    static Kotlin_concurrentWeakSweep: i32;
    static mut Kotlin_concurrentMarkMaxIterations: u32;
}

pub(super) unsafe fn mark(epoch: i64, roots: KRef) -> MarkResult {
    if !concurrent() {
        return MarkResult {
            marked: MarkStack::new(roots).drain(),
            suspended: true,
            closed: true,
        };
    }
    let attempts = if Kotlin_concurrentWeakSweep != 0 {
        Kotlin_concurrentMarkMaxIterations
    } else {
        0
    };
    CYCLE.mark(roots, attempts, || {
        super::cycle::suspend_for_marking(epoch, c"GC stop the world: finish marking");
    })
}

pub(super) fn end() {
    CYCLE.end();
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::TypeInfo;
    use std::{thread, vec::Vec};

    #[repr(C)]
    struct Node {
        mark: AtomicPtr<u8>,
        header: AtomicPtr<u8>,
        child: AtomicPtr<u8>,
    }

    fn header(info: &mut TypeInfo) -> KRef {
        static OFFSETS: [i32; 1] = [8];
        let address = ptr::from_mut(info);
        info.type_info = address;
        info.instance_size = 16;
        info.obj_offsets_count = 1;
        info.obj_offsets = OFFSETS.as_ptr();
        address.cast()
    }

    impl Node {
        fn new(header: KRef) -> Self {
            Self {
                mark: AtomicPtr::new(ptr::null_mut()),
                header: AtomicPtr::new(header),
                child: AtomicPtr::new(ptr::null_mut()),
            }
        }

        fn object(&self) -> KRef {
            ptr::from_ref(&self.header).cast_mut().cast()
        }
    }

    #[test]
    fn bounded_termination_drains_a_producer_finishing_during_suspension() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let [root, deleted] = core::array::from_fn(|_| Node::new(ty));
        unsafe {
            cycle.begin();
            let mut work = MarkStack::new(END);
            work.visit(root.object(), None);
            let producer = cycle.enter().unwrap();
            let result = cycle.mark(work.head, 2, || {
                producer.publish(deleted.object());
                drop(producer);
            });
            assert!(result.suspended && result.closed);
            assert_eq!(result.marked, 2);
            cycle.end();

            cycle.begin();
            let result = cycle.mark(END, 1, || panic!("unexpected suspension"));
            assert!(!result.suspended && result.closed);
            assert_eq!(result.marked, 0);
            cycle.end();
        }
    }

    #[test]
    fn bulk_deletion_preserves_duplicates_and_work_from_other_producers() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let nodes: Vec<_> = (0..400).map(|_| Node::new(ty)).collect();
        let mut slots: Vec<_> = nodes.iter().map(Node::object).collect();
        slots.extend_from_within(..);
        slots[0] = ptr::null_mut();
        slots[128] = END;
        cycle.begin();
        unsafe {
            cycle.remember(nodes[200].object());
            let owner = Node::new(ty);
            cycle.remember_range(owner.object(), slots.as_mut_ptr(), slots.len());
            slots.fill(ptr::null_mut());
            assert!(!cycle.try_close());
            assert_eq!(cycle.drain(), nodes.len() as u64);
            assert!(cycle.try_close());
            cycle.end();
        }
    }

    #[test]
    fn bulk_barrier_distinguishes_queued_arrays_from_completed_scans() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let owner = Node::new(ty);
        let old = Node::new(ty);
        let mut slot = old.object();
        cycle.begin();
        unsafe {
            for state in [SCANNED_ARRAY, ALLOCATED] {
                owner.mark.store(state, Release);
                cycle.remember_range(owner.object(), &mut slot, 1);
                assert!(old.mark.load(Relaxed).is_null());
            }
            owner.mark.store(END, Release);
            cycle.remember_range(owner.object(), &mut slot, 1);
            assert_eq!(cycle.drain(), 1);
        }
        cycle.end();
    }

    #[test]
    fn deleted_edges_and_weak_promotions_survive_closure() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let [root, deleted, promoted, white, new, later] = core::array::from_fn(|_| Node::new(ty));
        root.child.store(deleted.object(), Relaxed);
        unsafe {
            let mut work = MarkStack::new(END);
            work.visit(root.object(), None);
            cycle.begin();
            let producer = cycle.enter().unwrap();
            assert!(!cycle.try_close());
            drop(producer);
            cycle.remember(root.child.load(Relaxed));
            root.child.store(ptr::null_mut(), Relaxed);
            cycle.on_allocation(new.object());
            assert_eq!(cycle.weak_read(promoted.object()), promoted.object());
            assert_eq!(work.drain(), 1);
            assert!(!cycle.try_close());
            assert_eq!(cycle.drain(), 2);
            assert!(cycle.try_close());
            assert!(!cycle.marking());
            assert!(cycle.weak_read(white.object()).is_null());
            assert_eq!(cycle.weak_read(deleted.object()), deleted.object());
            assert_eq!(cycle.weak_read(new.object()), new.object());
            cycle.on_allocation(later.object());
            cycle.end();
            assert_eq!(new.mark.load(Relaxed), ALLOCATED);
            assert_eq!(later.mark.load(Relaxed), ALLOCATED);
            assert_eq!(cycle.weak_read(white.object()), white.object());
        }
    }

    #[test]
    fn concurrent_publishers_and_marker_claim_each_node_once() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let nodes: Vec<_> = (0..4096).map(|_| Node::new(ty)).collect();
        for pair in nodes.windows(2) {
            pair[0].child.store(pair[1].object(), Relaxed);
        }
        cycle.begin();
        let mut marked = 0;
        unsafe {
            thread::scope(|scope| {
                for _ in 0..4 {
                    scope.spawn(|| {
                        for node in nodes.iter().rev() {
                            cycle.remember(node.object());
                        }
                    });
                }
                let mut work = MarkStack::new(END);
                work.visit(nodes[0].object(), None);
                marked += work.drain();
                marked += cycle.drain();
            });
            marked += cycle.drain();
        }
        assert!(cycle.try_close());
        cycle.end();
        assert_eq!(marked, nodes.len() as u64);
        assert!(nodes.iter().all(|node| !node.mark.load(Relaxed).is_null()));
    }

    #[test]
    fn racing_weak_read_returns_only_objects_the_marker_will_keep() {
        let cycle = Cycle::new();
        let mut info = unsafe { core::mem::zeroed() };
        let ty = header(&mut info);
        let nodes: Vec<_> = (0..4096).map(|_| Node::new(ty)).collect();
        let start = std::sync::Barrier::new(2);
        cycle.begin();
        unsafe {
            thread::scope(|scope| {
                let reader = scope.spawn(|| {
                    start.wait();
                    nodes
                        .iter()
                        .filter(|node| !cycle.weak_read(node.object()).is_null())
                        .count()
                });
                start.wait();
                let mut marked = 0;
                loop {
                    marked += cycle.drain();
                    if cycle.try_close() {
                        break;
                    }
                }
                assert_eq!(marked as usize, reader.join().unwrap());
            });
        }
        cycle.end();
    }
}
