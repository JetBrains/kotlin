/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! External references may be retained and released by native threads even
//! during a stop-the-world pause. The registry owns node storage and reclaims
//! disposed, unlinked nodes after the root scan. Mutators insert at the root
//! head and publish their separate storage chains in constant time. Only the
//! collector unlinks roots or reclaims entries from a detached storage chain.

#[cfg(not(test))]
pub(crate) mod handles;

use crate::gc::{link, TAG_MASK};
use core::cell::UnsafeCell;
use core::mem::{size_of, MaybeUninit};
use core::ptr::{self, null_mut};
use core::sync::atomic::{AtomicBool, AtomicI32, AtomicPtr, AtomicUsize, Ordering::*};

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

// Layout checked in ExternalRCRef.cpp. The object can be cleared by the weak
// sweep. The count is positive for roots, zero for weak refs and MIN on disposal.
#[repr(C)]
struct Node {
    object: AtomicPtr<u8>,
    count: AtomicI32,
    next: AtomicPtr<Node>,
}

// Keep the root link in Node independent of this registry link. A node may
// enter the root set immediately, before its thread publishes its chain.
// The C++ adapter constructs ExternalRCRefImpl in the first field in place.
#[repr(C)]
struct Entry {
    node: MaybeUninit<Node>,
    next: usize,
}

#[repr(C)]
#[derive(Default)]
struct List {
    first: usize,
    last: *mut Entry,
}

// Mirrors ExternalRCRefRegistry::Chain. Both a mutator and the collector
// own a private list. Only the collector also receives published chains.
#[repr(C)]
#[derive(Default)]
pub(crate) struct Chain {
    entries: UnsafeCell<List>,
    pending: AtomicUsize,
}

// Shared producers only touch pending. The sole consumer accesses entries
// under the registry lock. Each mutator has exclusive access to its queue.
unsafe impl Sync for Chain {}

const _: () = assert!(size_of::<Entry>() == 32 && size_of::<Chain>() == 24);

#[derive(Default)]
pub(crate) struct WeakCounts {
    pub(crate) undisposed: u64,
    pub(crate) alive: u64,
    pub(crate) nulled: u64,
}

impl Chain {
    // Requires exclusive access to entries, independent of concurrent
    // publication to pending. A thread exiting during traversal publishes
    // to the next batch. Recompute the tail during traversal.
    unsafe fn detach(&self) -> *mut List {
        let list = self.entries.get();
        let pending = self.pending.swap(0, Acquire);
        if pending != 0 {
            if (*list).first == 0 {
                (*list).first = pending;
            } else {
                (*(*list).last).next = pending;
            }
        }
        list
    }

    // No locks or callbacks per entry. Relink only around reclaimed nodes.
    unsafe fn visit(&self, mut visit: impl FnMut(&Node)) {
        let list = self.detach();
        let mut cursor = &raw mut (*list).first;
        let mut last = null_mut();
        let mut address = (*list).first;
        while address != 0 {
            let entry = ptr::with_exposed_provenance_mut::<Entry>(address);
            let next = (*entry).next;
            let node = (*entry).node.assume_init_ref();
            if node.count.load(Acquire) == i32::MIN {
                // Disposal releases all earlier accesses, including any
                // insertion at the root head. Only a later scan can unlink
                // a root that was disposed after the current scan passed it.
                if node.next.load(Relaxed).is_null() {
                    *cursor = next;
                    free(entry.cast());
                    address = next;
                    continue;
                }
            } else {
                visit(node);
            }
            last = entry;
            cursor = &raw mut (*entry).next;
            address = next;
        }
        (*list).last = last;
    }
}

// The caller must initialize the returned slot before publication.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcAllocate(queue: &mut Chain) -> *mut Node {
    let list = queue.entries.get_mut();
    let entry = malloc(size_of::<Entry>()).cast::<Entry>();
    if entry.is_null() {
        abort();
    }
    (*entry).next = list.first;
    if list.first == 0 {
        list.last = entry;
    }
    list.first = entry.expose_provenance();
    entry.cast()
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_Rust_rcPublish(all: &Chain, queue: &mut Chain) {
    if queue.entries.get_mut().first == 0 {
        return;
    }
    let batch = core::mem::take(queue.entries.get_mut());
    // Never dereference the observed head. It may have been detached, freed
    // and recycled while this thread was preempted. If its address matches
    // again, prepend to the current chain at that address. The consumer
    // recovers fresh provenance from the live allocation after its swap.
    let mut head = all.pending.load(Relaxed);
    loop {
        (*batch.last).next = head;
        match all
            .pending
            .compare_exchange_weak(head, batch.first, Release, Relaxed)
        {
            Ok(_) => return,
            Err(actual) => head = actual,
        }
    }
}

// Only diagnostic iterators compete with weak sweep. No mutator needs
// this lock to publish references, even when the collector is suspended.
#[no_mangle]
extern "C" fn Kotlin_Rust_rcLock(busy: &AtomicBool) {
    while busy.swap(true, Acquire) {
        while busy.load(Relaxed) {
            crate::runtime::yield_thread();
        }
    }
}

#[no_mangle]
extern "C" fn Kotlin_Rust_rcUnlock(busy: &AtomicBool) {
    busy.store(false, Release);
}

pub(crate) unsafe fn process_weaks(chain: &Chain, busy: &AtomicBool) -> WeakCounts {
    Kotlin_Rust_rcLock(busy);
    let counts = sweep(chain);
    Kotlin_Rust_rcUnlock(busy);
    counts
}

unsafe fn sweep(chain: &Chain) -> WeakCounts {
    let mut counts = WeakCounts::default();
    chain.visit(|node| {
        let object = node.object.load(Acquire);
        if object.is_null() {
            counts.undisposed += 1;
        } else if (*object.cast::<AtomicPtr<u8>>()).load(Relaxed).addr() & TAG_MASK != 0
            || !link(object).load(Relaxed).is_null()
        {
            counts.alive += 1;
        } else {
            // Marking is closed. Readers either run the marked-only barrier
            // or are suspended until the sweep is visible.
            node.object.store(null_mut(), Relaxed);
            counts.nulled += 1;
        }
    });
    counts
}

// The generic iterator is used by C++ registry tests outside a GC cycle.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcBegin(chain: &Chain) -> *mut Node {
    chain.visit(|_| {});
    ptr::with_exposed_provenance_mut((*chain.entries.get()).first)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcAdvance(node: *mut Node) -> *mut Node {
    ptr::with_exposed_provenance_mut((*node.cast::<Entry>()).next)
}

// Only called at teardown, with exclusive ownership of all entries.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcClear(chain: &mut Chain) {
    let mut address = core::mem::take(&mut *chain.detach()).first;
    while address != 0 {
        let entry = ptr::with_exposed_provenance_mut::<Entry>(address);
        address = (*entry).next;
        free(entry.cast());
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcRetain(
    node: *mut Node,
    head: extern "C" fn() -> *mut Node,
) -> i32 {
    let old = (*node).count.fetch_add(1, Relaxed);
    // ObjC can reenter retain while deallocating an already cleared referent.
    if old == 0 && !(*node).object.load(Relaxed).is_null() {
        Kotlin_Rust_rcInsert(head(), node);
    }
    old
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcRelease(node: *mut Node) -> i32 {
    release(node, || {
        // A late pthread destructor may release the last exception_ptr
        // after compiler TLS and ThreadData are gone. Only a live POSIX
        // binding can use the runnable deletion barrier. Foreign and
        // standalone callers take a native root-scan ticket instead.
        let state = crate::runtime::attached_state(ptr::null_mut());
        !state.is_null() && (*state).load(Relaxed) == crate::safepoint::RUNNABLE
    })
}

#[inline]
unsafe fn release(node: *mut Node, runnable: impl Fn() -> bool) -> i32 {
    let count = &(*node).count;
    if !crate::gc::is_concurrent() {
        return count.fetch_sub(1, Relaxed);
    }

    let mut old = count.load(Relaxed);
    loop {
        let result = if old != 1 {
            // A non-final decrement cannot remove a root. Even the thread
            // state lookup is unnecessary in this case.
            count.compare_exchange_weak(old, old.wrapping_sub(1), Relaxed, Relaxed)
        } else if runnable() {
            // No safepoint between publication and the decrement. Pair the
            // release with the root scanner's acquire of the count.
            if crate::gc::marking() {
                crate::gc::remember((*node).object.load(Acquire));
            }
            count.compare_exchange(1, 0, Release, Relaxed)
        } else {
            crate::gc::release_native(count)
        };
        match result {
            Ok(before) => return before,
            Err(current) => old = current,
        }
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcDispose(node: *mut Node) {
    // Pairs with Chain::visit. The caller has sole ownership at this
    // point. Do not access the node after publishing MIN.
    (*node).count.store(i32::MIN, Release);
}

// Only the constructor can reach the new node. A plain link store is
// enough until the head CAS publishes it, even with concurrent producers.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcInsertNew(head: *mut Node, node: *mut Node) {
    let first = (*head).next.load(Acquire);
    (*node).next.store(first, Relaxed);
    push_root(head, node, first);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcInsert(head: *mut Node, node: *mut Node) {
    let first = (*head).next.load(Acquire);
    let link = &(*node).next;
    let mut observed = ptr::null_mut::<Node>();
    loop {
        // If already linked, publish the 0->1 transition with a same-value
        // RMW. The scanner either sees this release when clearing the link
        // and rechecks the count, or wins the race and we insert anew.
        let desired = if observed.is_null() { first } else { observed };
        match link.compare_exchange(observed, desired, AcqRel, Acquire) {
            Ok(_) if !observed.is_null() => return,
            Ok(_) => break,
            Err(actual) => observed = actual,
        }
    }

    push_root(head, node, first);
}

#[inline]
unsafe fn push_root(head: *mut Node, node: *mut Node, mut first: *mut Node) {
    // We own the non-null link until publishing at the head. Other producers
    // can change the head, but cannot splice a node into the middle.
    while let Err(actual) = (*head)
        .next
        .compare_exchange_weak(first, node, AcqRel, Acquire)
    {
        first = actual;
        (*node).next.store(first, Release);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcNext(
    head: *mut Node,
    tail: *mut Node,
    prev: *mut Node,
) -> *mut Node {
    next_root(head, tail, prev)
}

// Walk the intrusive strong roots directly, so the marker never crosses the
// language boundary for individual entries. Only the collector can unlink.
pub(crate) unsafe fn scan_roots(head: *mut u8, tail: *mut u8, mut visit: impl FnMut(*mut u8)) {
    let head = head.cast::<Node>();
    let tail = tail.cast::<Node>();
    let mut node = head;
    loop {
        node = next_root(head, tail, node);
        if node == tail {
            return;
        }
        visit((*node).object.load(Acquire));
    }
}

#[inline]
unsafe fn next_root(head: *mut Node, tail: *mut Node, mut prev: *mut Node) -> *mut Node {
    let mut node = (*prev).next.load(Acquire);
    // A final release may have published the deleted root before decrementing
    // the count. Acquire that publication before unlinking the node.
    while node != tail && (*node).count.load(Acquire) <= 0 {
        let next = (*node).next.load(Acquire);
        // Only a concurrent push can displace the predecessor. Follow the
        // new chain to find the original candidate without re-scanning it.
        while let Err(actual) = (*prev).next.compare_exchange(node, next, AcqRel, Acquire) {
            prev = actual;
        }
        (*node).next.swap(ptr::null_mut(), AcqRel);
        if (*node).count.load(Relaxed) > 0 {
            Kotlin_Rust_rcInsert(head, node);
        }
        node = next;
    }
    node
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{thread, vec::Vec};

    impl Node {
        fn new() -> Self {
            Self {
                object: AtomicPtr::new(ptr::dangling_mut()),
                count: AtomicI32::new(0),
                next: AtomicPtr::new(ptr::null_mut()),
            }
        }

        fn raw(&self) -> *mut Self {
            ptr::from_ref(self).cast_mut()
        }

        unsafe fn create(queue: &mut Chain, object: *mut u8) -> *mut Self {
            let slot = Kotlin_Rust_rcAllocate(queue);
            slot.write(Self {
                object: AtomicPtr::new(object),
                ..Self::new()
            });
            slot
        }
    }

    #[test]
    fn only_a_final_release_checks_thread_state_and_a_retain_forces_retry() {
        static NODE: Node = Node {
            object: AtomicPtr::new(null_mut()),
            count: AtomicI32::new(1),
            next: AtomicPtr::new(null_mut()),
        };
        fn retain_before_decrement() -> bool {
            NODE.count.fetch_add(1, Relaxed);
            false
        }
        fn runnable() -> bool {
            true
        }
        unsafe {
            assert_eq!(release(NODE.raw(), retain_before_decrement), 2);
            assert_eq!(release(NODE.raw(), runnable), 1);
        }
        assert_eq!(NODE.count.load(Relaxed), 0);
    }

    #[test]
    fn an_iterator_excludes_sweep_but_allows_publication() {
        let mut all = Chain::default();
        let busy = AtomicBool::new(false);
        let entered = std::sync::Barrier::new(2);
        Kotlin_Rust_rcLock(&busy);
        std::thread::scope(|scope| unsafe {
            let collector = scope.spawn(|| {
                entered.wait();
                process_weaks(&all, &busy)
            });
            entered.wait();
            let mut queue = Chain::default();
            Node::create(&mut queue, null_mut());
            Kotlin_Rust_rcPublish(&all, &mut queue);
            Kotlin_Rust_rcUnlock(&busy);
            assert_eq!(collector.join().unwrap().undisposed, 1);
            assert!(!busy.load(Relaxed));
        });
        unsafe { Kotlin_Rust_rcClear(&mut all) };
    }

    #[test]
    fn weak_sweep_handles_black_allocations_permanent_objects_and_repeated_clearing() {
        let mut chain = Chain::default();
        let live = [
            AtomicPtr::new(ptr::dangling_mut()),
            AtomicPtr::new(null_mut()),
        ];
        let black = [
            AtomicPtr::new(crate::gc::ALLOCATED),
            AtomicPtr::new(null_mut()),
        ];
        let dead = [AtomicPtr::new(null_mut::<u8>()), AtomicPtr::new(null_mut())];
        let permanent = AtomicPtr::new(ptr::without_provenance_mut::<u8>(1));
        unsafe {
            let object = |header: &AtomicPtr<u8>| ptr::from_ref(header).cast_mut().cast();
            let refs = [object(&live[1]), object(&black[1]), object(&permanent)];
            let nodes = refs.map(|p| Node::create(&mut chain, p));
            let white = Node::create(&mut chain, object(&dead[1]));
            Node::create(&mut chain, null_mut());
            let first = sweep(&mut chain);
            assert_eq!((first.alive, first.nulled, first.undisposed), (3, 1, 1));
            assert!((*white).object.load(Relaxed).is_null());
            let second = sweep(&mut chain);
            assert_eq!((second.alive, second.nulled, second.undisposed), (3, 0, 2));
            assert_eq!(nodes.map(|p| (*p).object.load(Relaxed)), refs);
            Kotlin_Rust_rcClear(&mut chain);
            assert!(Kotlin_Rust_rcBegin(&chain).is_null());
        }
    }

    #[test]
    fn sweep_defers_reclamation_of_disposed_roots_until_unlinked() {
        let mut chain = Chain::default();
        let head = Node::new();
        let tail = Node::new();
        head.next.store(tail.raw(), Relaxed);
        unsafe {
            let root = Node::create(&mut chain, ptr::dangling_mut());
            Kotlin_Rust_rcInsert(head.raw(), root);
            Kotlin_Rust_rcDispose(root);
            let counts = sweep(&mut chain);
            assert_eq!((counts.alive, counts.nulled, counts.undisposed), (0, 0, 0));
            assert_eq!(Kotlin_Rust_rcBegin(&chain), root);
            scan_roots(head.raw().cast(), tail.raw().cast(), |_| {
                panic!("disposed root")
            });
            sweep(&mut chain);
            assert!(Kotlin_Rust_rcBegin(&chain).is_null());
        }
    }

    #[test]
    fn publishing_during_sweep_preserves_late_arrivals_and_repairs_the_tail() {
        let all = Chain::default();
        let mut queue = Chain::default();
        unsafe {
            let old = Node::create(&mut queue, null_mut());
            let first = Node::create(&mut queue, null_mut());
            Kotlin_Rust_rcDispose(old);
            Kotlin_Rust_rcPublish(&all, &mut queue);
            let last = Node::create(&mut queue, null_mut());
            all.visit(|_| Kotlin_Rust_rcPublish(&all, &mut queue));
            assert_eq!(Kotlin_Rust_rcBegin(&all), first);
            assert_eq!(Kotlin_Rust_rcAdvance(first), last);
            assert!(Kotlin_Rust_rcAdvance(last).is_null());
            assert_eq!(sweep(&all).undisposed, 2);
            Kotlin_Rust_rcDispose(first);
            Kotlin_Rust_rcDispose(last);
            assert!(Kotlin_Rust_rcBegin(&all).is_null());
        }
    }

    #[test]
    fn multiple_publishers_can_detach_while_sweeping_recycled_storage() {
        let all = Chain::default();
        let writers = AtomicUsize::new(4);
        unsafe {
            thread::scope(|scope| {
                for _ in 0..4 {
                    scope.spawn(|| {
                        let mut queue = Chain::default();
                        for i in 0..4096 {
                            let disposed = Node::create(&mut queue, null_mut());
                            Kotlin_Rust_rcDispose(disposed);
                            if i % 16 == 0 {
                                Node::create(&mut queue, null_mut());
                            }
                            Kotlin_Rust_rcPublish(&all, &mut queue);
                        }
                        writers.fetch_sub(1, Release);
                    });
                }
                while writers.load(Acquire) != 0 {
                    sweep(&all);
                }
            });
            assert_eq!(sweep(&all).undisposed, 4 * (4096 / 16));
            let mut cursor = Kotlin_Rust_rcBegin(&all);
            while !cursor.is_null() {
                let next = Kotlin_Rust_rcAdvance(cursor);
                Kotlin_Rust_rcDispose(cursor);
                cursor = next;
            }
            assert!(Kotlin_Rust_rcBegin(&all).is_null());
        }
    }

    #[test]
    fn native_promotions_during_a_scan_cannot_lose_or_duplicate_roots() {
        let head = Node::new();
        let tail = Node::new();
        head.next.store(tail.raw(), Relaxed);
        let nodes: Vec<_> = (0..4096).map(|_| Node::new()).collect();
        unsafe {
            thread::scope(|scope| {
                for chunk in nodes.chunks(1024) {
                    let head = &head;
                    scope.spawn(move || {
                        for node in chunk {
                            Kotlin_Rust_rcInsertNew(head.raw(), node.raw());
                        }
                    });
                }
            });
            thread::scope(|scope| {
                for chunk in nodes.chunks(1024) {
                    let head = &head;
                    scope.spawn(move || {
                        for node in chunk.iter().rev() {
                            node.count.fetch_add(1, Relaxed);
                            Kotlin_Rust_rcInsert(head.raw(), node.raw());
                        }
                    });
                }
                scan_roots(head.raw().cast(), tail.raw().cast(), |_| {});
            });
            let mut observed = 0;
            scan_roots(head.raw().cast(), tail.raw().cast(), |_| observed += 1);
            assert_eq!(observed, nodes.len());
            let mut cursor = head.raw();
            for _ in 0..nodes.len() {
                cursor = Kotlin_Rust_rcNext(head.raw(), tail.raw(), cursor);
                assert_ne!(cursor, tail.raw());
                assert_eq!((*cursor).count.fetch_sub(1, Relaxed), 1);
            }
            assert_eq!(
                Kotlin_Rust_rcNext(head.raw(), tail.raw(), cursor),
                tail.raw()
            );
            assert_eq!(
                Kotlin_Rust_rcNext(head.raw(), tail.raw(), head.raw()),
                tail.raw()
            );
            for node in &nodes {
                assert!(node.next.load(Acquire).is_null());
                Kotlin_Rust_rcDispose(node.raw());
                assert_eq!(node.count.load(Acquire), i32::MIN);
            }
        }
    }
}
