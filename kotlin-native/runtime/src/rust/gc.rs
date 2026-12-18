/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The Rust allocator reserves one zeroed pointer before each heap object. On first
//! discovery this word becomes the link in an intrusive stack. Popping leaves
//! it non-null so duplicate edges and cycles need no separate visited set.
//! Concurrent collectors share that same word with mutator deletion barriers.

mod concurrent;
#[cfg(test)]
pub(crate) use concurrent::properties;
#[cfg(not(test))]
pub(crate) use concurrent::Kotlin_rust_gc_weakRead as weak_read;
pub(crate) mod cycle;
mod lock;
mod roots;
pub(crate) use roots::threads;
pub(crate) mod stats;
pub(crate) use concurrent::concurrent as is_concurrent;
pub(crate) use concurrent::Kotlin_rust_gc_onAllocation as on_allocation;
pub(crate) use concurrent::{marking, remember, remember_range};
pub(crate) use cycle::release_native;

use crate::{ArrayHeader, KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering};

pub(crate) const TAG_MASK: usize = 3;
const END: KRef = ptr::without_provenance_mut(1);
// Black allocations are never pushed. Sweep accounts for these separately.
pub(crate) const ALLOCATED: KRef = ptr::without_provenance_mut(2);
// Only after popping a reference array can we reuse its link for completion.
const SCANNED_ARRAY: KRef = ptr::without_provenance_mut(3);

#[inline(always)]
pub(crate) unsafe fn link<'a>(object: KRef) -> &'a AtomicPtr<u8> {
    &*object.cast::<AtomicPtr<u8>>().sub(1)
}

#[inline(always)]
unsafe fn claim(link: &AtomicPtr<u8>, next: KRef) -> bool {
    if concurrent::concurrent() {
        link.compare_exchange(ptr::null_mut(), next, Ordering::Release, Ordering::Relaxed)
            .is_ok()
    } else {
        // The caller already checked the word. STW has no competing publishers.
        link.store(next, Ordering::Relaxed);
        true
    }
}

struct MarkStack {
    head: KRef,
}

#[inline(always)]
unsafe fn heap_header(object: KRef) -> Option<KRef> {
    if object.addr() <= 1 {
        return None;
    }
    // Stack and permanent objects are scanned directly by the root visitor.
    let meta = (*object.cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
    (meta.addr() & TAG_MASK == 0).then_some(meta)
}

impl MarkStack {
    fn new(head: KRef) -> Self {
        // The bottom link must be non-null to mark the first object as visited.
        Self {
            head: if head.is_null() { END } else { head },
        }
    }

    #[inline]
    unsafe fn visit(&mut self, object: KRef, marked: Option<&mut u64>) {
        if let Some(meta) = heap_header(object) {
            self.enqueue_heap(object, meta, marked);
        }
    }

    #[inline]
    unsafe fn enqueue_heap(
        &mut self,
        mut object: KRef,
        mut meta: KRef,
        mut marked: Option<&mut u64>,
    ) {
        loop {
            let word = link(object);
            if !word.load(Ordering::Relaxed).is_null() {
                return;
            }
            // Only drain passes a counter. Leave root capture bounded even
            // when the first root leads to a long chain.
            if let Some(total) = marked.as_deref_mut() {
                let info = meta.cast::<*const TypeInfo>().read();
                let count = (*info).obj_offsets_count;
                // Extra metadata can add a weak wrapper edge. Reference arrays
                // have a positive offsets count but no offsets table.
                if meta.cast_const() == info.cast()
                    && (count == 0 || (count == 1 && (*info).instance_size >= 0))
                {
                    if !claim(word, END) {
                        return;
                    }
                    *total += 1;
                    if count == 0 {
                        return;
                    }
                    // A single successor needs no stack entry. Claim its
                    // predecessor first so cycles stop on the visited check.
                    let offset = (*info).obj_offsets.read() as usize;
                    object = (*object.add(offset).cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
                    let Some(header) = heap_header(object) else {
                        return;
                    };
                    meta = header;
                    continue;
                }
            }
            if claim(word, self.head) {
                self.head = object;
            }
            return;
        }
    }

    #[inline]
    unsafe fn trace(&mut self, object: KRef, info: *const TypeInfo, mut marked: Option<&mut u64>) {
        // RTTIGenerator gives kotlin.Array a positive reference count even
        // though it has no field offsets. Primitive arrays and strings are leaves.
        let count = (*info).obj_offsets_count;
        if count == 0 {
            return;
        }
        if (*info).instance_size < 0 {
            let array = object.cast::<ArrayHeader>();
            let elements = array.add(1).cast::<AtomicPtr<u8>>();
            for index in 0..(*array).count as usize {
                self.visit(
                    (*elements.add(index)).load(Ordering::Acquire),
                    marked.as_deref_mut(),
                );
            }
            if marked.is_some() && concurrent::concurrent() {
                // Only drain passes a count. Stack and permanent roots have no
                // link. Publish the entire scan before writers skip the barrier.
                link(object).store(SCANNED_ARRAY, Ordering::Release);
            }
        } else {
            let offsets = (*info).obj_offsets;
            for index in 0..count as usize {
                let offset = offsets.add(index).read() as usize;
                let field = (*object.add(offset).cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
                self.visit(field, marked.as_deref_mut());
            }
        }
    }

    unsafe fn drain(&mut self) -> u64 {
        let mut marked = 0;
        while self.head != END {
            let object = self.head;
            self.head = link(object).load(Ordering::Relaxed);
            marked += 1;

            // Both TypeInfo and ExtraObjectData start with a TypeInfo pointer.
            // Pair with metadata installation before accessing the extra fields.
            let header = &*object.cast::<AtomicPtr<u8>>();
            let meta = header.load(Ordering::Acquire);
            let info = meta.cast::<*const TypeInfo>().read();
            self.trace(object, info, Some(&mut marked));
            if meta.cast_const() != info.cast() {
                // A live referent owns its RegularWeakReferenceImpl. Its reverse
                // edge is weak and the registry clears it after tracing finishes.
                self.visit(crate::heap::sweep::weak_wrapper(meta), Some(&mut marked));
            }
        }
        marked
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_trace(head: &mut KRef, object: KRef, info: *const TypeInfo) {
    let mut stack = MarkStack::new(*head);
    stack.trace(object, info, None);
    *head = stack.head;
}

#[cfg(test)]
mod tests {
    use super::roots::{scan_thread, ThreadRoots, FRAME_WORDS};
    use super::*;
    use crate::memory::Frame;
    use std::vec;

    unsafe fn enqueue(head: &mut KRef, object: KRef) {
        let mut stack = MarkStack::new(*head);
        stack.visit(object, None);
        *head = stack.head;
    }

    // Model the exact mark-word / ObjHeader boundary used by the allocator.
    #[repr(C)]
    #[derive(Clone, Copy)]
    struct Node {
        link: KRef,
        header: KRef,
        first: KRef,
        scalar: KRef,
        last: KRef,
    }

    impl Node {
        fn new(header: KRef) -> Self {
            Self {
                link: ptr::null_mut(),
                header,
                first: ptr::null_mut(),
                scalar: ptr::null_mut(),
                last: ptr::null_mut(),
            }
        }

        fn object(&mut self) -> KRef {
            ptr::addr_of_mut!(self.header).cast()
        }
    }

    fn type_info(size: i32, offsets: &'static [i32]) -> TypeInfo {
        let mut info: TypeInfo = unsafe { core::mem::zeroed() };
        info.instance_size = size;
        info.obj_offsets_count = offsets.len() as i32;
        info.obj_offsets = offsets.as_ptr();
        info
    }

    fn header(info: &mut TypeInfo) -> KRef {
        let address = ptr::from_mut(info);
        info.type_info = address;
        address.cast()
    }

    #[test]
    fn thread_scan_skips_parameters_and_counts_slots_separately_from_live_objects() {
        #[repr(C)]
        struct TestFrame<const N: usize> {
            overlay: Frame,
            slots: [KRef; N],
        }

        impl<const N: usize> TestFrame<N> {
            fn new(previous: *mut Frame, parameters: i32, slots: [KRef; N]) -> Self {
                Self {
                    overlay: Frame {
                        previous,
                        parameters,
                        count: (FRAME_WORDS + N) as i32,
                    },
                    slots,
                }
            }

            fn frame(&mut self) -> *mut Frame {
                ptr::from_mut(self).cast()
            }
        }

        let mut info = type_info(32, &[8, 24]);
        let ty = header(&mut info);
        let mut parameter = Node::new(ty);
        let mut shared = Node::new(ty);
        let mut stack_child = Node::new(ty);
        let mut tls_child = Node::new(ty);
        let mut stack = Node::new(ty.map_addr(|addr| addr | 3));
        let mut permanent = Node::new(ty.map_addr(|addr| addr | 1));
        stack.last = stack_child.object();
        permanent.first = tls_child.object();

        let ignored = parameter.object();
        let repeated = shared.object();
        let mut outer = TestFrame::new(ptr::null_mut(), 1, [ignored, repeated, ptr::null_mut()]);
        let mut empty = TestFrame::new(outer.frame(), 1, [ignored]);
        let mut inner = TestFrame::new(empty.frame(), 0, [stack.object(), repeated, END]);
        let tls = [permanent.object(), ptr::null_mut(), END, repeated, repeated];
        let mut roots = ThreadRoots::new();
        unsafe {
            let counts = scan_thread(&mut roots, inner.frame(), tls.as_ptr(), tls.len());
            assert_eq!((counts.stack, counts.tls), (3, 3));
            let counts = scan_thread(&mut roots, ptr::null(), ptr::null(), 0);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            assert!(shared.link.is_null());
            assert!(!stack_child.link.is_null());
            assert!(!tls_child.link.is_null());
            assert_eq!(MarkStack::new(roots.enqueue()).drain(), 3);
        }
        assert!(parameter.link.is_null());
        assert!(stack.link.is_null());
        assert!(permanent.link.is_null());
        assert!(!shared.link.is_null());
        assert!(!stack_child.link.is_null());
        assert!(!tls_child.link.is_null());
    }

    #[test]
    fn tagged_roots_are_traced_before_resumption_even_in_a_large_frame() {
        let mut info = type_info(32, &[8]);
        let ty = header(&mut info);
        let mut child = Node::new(ty);
        let mut heap = Node::new(ty);
        let mut stack = Node::new(ty.map_addr(|addr| addr | 3));
        stack.first = child.object();
        let mut slots = [heap.object(); roots::CAPACITY + 2];
        slots[1] = stack.object();
        slots[roots::CAPACITY + 1] = stack.object();
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let counts = scan_thread(&mut snapshot, ptr::null(), slots.as_ptr(), slots.len());
            assert_eq!(counts.tls, slots.len() as u64);
            assert!(!child.link.is_null());
            assert!(heap.link.is_null());
            // Only the heap root may remain deferred across resumption.
            stack.first = ptr::null_mut();
            assert_eq!(MarkStack::new(snapshot.enqueue()).drain(), 2);
            assert!(stack.link.is_null());
        }
    }

    #[test]
    fn overflow_and_mutator_publication_share_the_root_snapshot() {
        let mut info = type_info(32, &[]);
        let ty = header(&mut info);
        let mut nodes = vec![Node::new(ty); roots::CAPACITY + 2];
        let mut slots: std::vec::Vec<_> = nodes.iter_mut().map(Node::object).collect();
        let first = slots[0];
        let second = slots[1];
        // The last slot overflows with an object already captured in the buffer.
        slots.push(first);
        let mut snapshot = ThreadRoots::new();
        unsafe {
            let counts = scan_thread(&mut snapshot, ptr::null(), slots.as_ptr(), slots.len());
            assert_eq!(counts.tls, slots.len() as u64);
            assert!(!link(first).load(Ordering::Relaxed).is_null());
            assert!(link(second).load(Ordering::Relaxed).is_null());
            // After resumption the original slots may vanish and a deletion
            // barrier may claim a buffered object before the marker sees it.
            drop(slots);
            let mut published = MarkStack::new(END);
            published.visit(second, None);
            let marked = MarkStack::new(snapshot.enqueue()).drain();
            assert_eq!(marked, nodes.len() as u64 - 1);
            assert_eq!(published.drain(), 1);
        }
        assert!(nodes.iter().all(|node| !node.link.is_null()));
    }

    #[test]
    fn global_batches_count_live_slots_and_trace_permanent_fields() {
        let mut info = type_info(32, &[8, 24]);
        let ty = header(&mut info);
        let mut repeated = Node::new(ty);
        let mut child = Node::new(ty);
        let mut permanent = Node::new(ty.map_addr(|addr| addr | 1));
        permanent.last = child.object();
        let mut values = [repeated.object(), ptr::null_mut(), END, permanent.object()];
        let slots = values.each_mut().map(ptr::from_mut);
        let mut work = MarkStack::new(END);
        unsafe {
            for _ in 0..2 {
                let count = roots::scan_slots(&mut work, slots.as_ptr(), slots.len());
                assert_eq!(count, 2);
            }
            assert_eq!(work.drain(), 2);
        }
        assert!(permanent.link.is_null());
        assert!(!repeated.link.is_null());
        assert!(!child.link.is_null());
    }

    #[test]
    fn single_reference_chains_need_no_pending_work_during_mark() {
        let mut info = type_info(32, &[24]);
        let ty = header(&mut info);
        let mut nodes = vec![Node::new(ty); 100_000];
        let base = nodes.as_mut_ptr();
        let mut work = MarkStack::new(END);
        let mut marked = 0;
        unsafe {
            for i in 0..nodes.len() {
                let next = base.add((i + 1) % nodes.len());
                (*base.add(i)).last = ptr::addr_of_mut!((*next).header).cast();
            }
            let first = ptr::addr_of_mut!((*base).header).cast();
            work.visit(first, Some(&mut marked));
            work.visit(first, Some(&mut marked));
        }
        assert_eq!(marked, nodes.len() as u64);
        assert_eq!(work.head, END);
        assert!(nodes.iter().all(|node| node.link == END));
    }

    #[test]
    fn single_reference_path_stops_before_a_tagged_object() {
        let mut info = type_info(32, &[8]);
        let ty = header(&mut info);
        let mut node = Node::new(ty);
        let mut permanent = Node::new(ty.map_addr(|address| address | 1));
        node.first = permanent.object();
        let mut work = MarkStack::new(END);
        let mut marked = 0;
        unsafe { work.visit(node.object(), Some(&mut marked)) };
        assert_eq!(marked, 1);
        assert_eq!(work.head, END);
        assert!(permanent.link.is_null());
    }

    #[test]
    fn deep_cycle_and_duplicate_roots_are_traced_iteratively_once() {
        let mut info = type_info(32, &[8, 24]);
        let ty = header(&mut info);
        let mut nodes = vec![Node::new(ty); 100_000];
        let mut dead = Node::new(ty);
        let scalar = dead.object();
        let base = nodes.as_mut_ptr();
        let mut head = ptr::null_mut();
        unsafe {
            for i in 0..nodes.len() {
                let node = base.add(i);
                (*node).first = ptr::addr_of_mut!((*base.add((i + 1) % nodes.len())).header).cast();
                (*node).last = (*node).first;
                (*node).scalar = scalar;
            }
            let root = ptr::addr_of_mut!((*base).header).cast();
            enqueue(&mut head, root);
            enqueue(&mut head, root);
            assert_eq!(MarkStack::new(head).drain(), nodes.len() as u64);
        }
        assert!(nodes.iter().all(|node| !node.link.is_null()));
        assert!(dead.link.is_null());
    }

    #[test]
    fn non_heap_roots_have_no_mark_word_and_are_traced_independently() {
        let mut info = type_info(32, &[8, 24]);
        let ty = header(&mut info);
        let mut heap = Node::new(ty);
        let mut stack = Node::new(ty.map_addr(|addr| addr | 3));
        let mut permanent = Node::new(ty.map_addr(|addr| addr | 1));
        stack.last = permanent.object();
        permanent.first = heap.object();
        let mut head = ptr::null_mut();
        unsafe {
            Kotlin_rust_gc_trace(&mut head, stack.object(), &info);
            assert_eq!(MarkStack::new(head).drain(), 0);
            Kotlin_rust_gc_trace(&mut head, permanent.object(), &info);
            assert_eq!(MarkStack::new(head).drain(), 1);
        }
        assert!(stack.link.is_null());
        assert!(permanent.link.is_null());
        assert!(!heap.link.is_null());
    }

    #[test]
    fn arrays_scan_only_references_within_the_declared_length() {
        #[repr(C)]
        struct Array {
            link: KRef,
            header: ArrayHeader,
            elements: [KRef; 3],
        }

        let mut info = type_info(32, &[]);
        let ty = header(&mut info);
        let mut live = Node::new(ty);
        let mut dead = Node::new(ty);
        let mut array_info = type_info(-8, &[0]);
        let mut array = Array {
            link: ptr::null_mut(),
            header: ArrayHeader {
                type_info_or_meta: header(&mut array_info),
                count: 2,
            },
            elements: [ptr::null_mut(), live.object(), dead.object()],
        };
        let mut head = ptr::null_mut();
        unsafe {
            enqueue(&mut head, ptr::addr_of_mut!(array.header).cast());
            assert_ne!(array.link, SCANNED_ARRAY);
            assert_eq!(MarkStack::new(head).drain(), 2);
            assert_eq!(array.link, SCANNED_ARRAY);
        }
        assert!(!live.link.is_null());
        assert!(dead.link.is_null());

        // Reuse the same storage as a primitive array containing pointer-like data.
        let mut primitive_info = type_info(-8, &[]);
        array.header.type_info_or_meta = header(&mut primitive_info);
        array.link = ptr::null_mut();
        array.header.count = 3;
        head = ptr::null_mut();
        unsafe {
            enqueue(&mut head, ptr::addr_of_mut!(array.header).cast());
            assert_eq!(MarkStack::new(head).drain(), 1);
        }
        assert!(dead.link.is_null());
    }

    #[test]
    fn weak_wrapper_survives_with_its_referent_but_does_not_keep_it_alive() {
        let mut root_info = type_info(32, &[8, 24]);
        let mut root = Node::new(header(&mut root_info));
        let mut info = type_info(32, &[]);
        let ty = header(&mut info);
        let mut wrapper = Node::new(ty);
        let mut metadata = [
            ty,
            ptr::null_mut(),
            ptr::null_mut(),
            wrapper.object().map_addr(|p| p | 1),
        ];
        let mut owner = Node::new(metadata.as_mut_ptr().cast());
        wrapper.scalar = owner.object();
        root.first = owner.object();
        let mut head = ptr::null_mut();
        unsafe {
            enqueue(&mut head, wrapper.object());
            assert_eq!(MarkStack::new(head).drain(), 1);
            assert!(owner.link.is_null());
            wrapper.link = ptr::null_mut();
            head = ptr::null_mut();
            enqueue(&mut head, root.object());
            assert_eq!(MarkStack::new(head).drain(), 3);
        }
        assert!(!wrapper.link.is_null());
    }
}
