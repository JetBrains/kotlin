/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! External references may be retained and released by native threads even
//! during a stop-the-world pause. The registry owns node storage and reclaims
//! disposed, unlinked nodes after the root scan. Only the GC unlinks nodes.
//! Mutators only insert at the head, so a scan never chases new work.

use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicPtr, Ordering::*};

// Layout checked in ExternalRCRef.cpp. The object can be cleared by the weak
// sweep. The count is positive for roots, zero for weak refs and MIN on disposal.
#[repr(C)]
struct Node {
    object: AtomicPtr<u8>,
    count: AtomicI32,
    next: AtomicPtr<Node>,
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

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcDispose(node: *mut Node) {
    // Pairs with nextAlive in ExternalRCRefRegistry.cpp. The caller has sole
    // ownership at this point. Do not access the node after publishing MIN.
    (*node).count.store(i32::MIN, Release);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcInsert(head: *mut Node, node: *mut Node) {
    let mut first = (*head).next.load(Acquire);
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

    // We own the non-null link until publishing at the head. Other producers
    // can change the head, but cannot splice a node into the middle.
    while let Err(actual) = (*head)
        .next
        .compare_exchange_weak(first, node, AcqRel, Acquire)
    {
        first = actual;
        link.store(first, Release);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_rcNext(
    head: *mut Node,
    tail: *mut Node,
    mut prev: *mut Node,
) -> *mut Node {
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
    }

    #[test]
    fn native_promotions_during_a_scan_cannot_lose_or_duplicate_roots() {
        let head = Node::new();
        let tail = Node::new();
        head.next.store(tail.raw(), Relaxed);
        let nodes: Vec<_> = (0..4096).map(|_| Node::new()).collect();
        unsafe {
            for node in &nodes {
                Kotlin_Rust_rcInsert(head.raw(), node.raw());
            }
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
                let mut cursor = head.raw();
                while cursor != tail.raw() {
                    cursor = Kotlin_Rust_rcNext(head.raw(), tail.raw(), cursor);
                }
            });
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
