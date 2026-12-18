/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The Rust allocator reserves one zeroed pointer before each heap object. On first
//! discovery this word becomes the link in an intrusive stack. Popping leaves
//! it non-null so duplicate edges and cycles need no separate visited set.
//! Concurrent collectors share that same word with mutator deletion barriers.

mod concurrent;
pub(crate) use concurrent::{marking, remember, remember_range};

use crate::{memory::Frame, ArrayHeader, KRef, TypeInfo};
use core::mem::size_of;
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering};

const TAG_MASK: usize = 3;
const END: KRef = ptr::without_provenance_mut(1);
// Black allocations are never pushed. Sweep accounts for these separately.
pub(crate) const ALLOCATED: KRef = ptr::without_provenance_mut(2);
const FRAME_WORDS: usize = size_of::<Frame>() / size_of::<KRef>();

#[inline(always)]
unsafe fn link<'a>(object: KRef) -> &'a AtomicPtr<u8> {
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

#[repr(C)]
struct ThreadRootCounts {
    stack: u64,
    tls: u64,
}

struct MarkStack {
    head: KRef,
}

impl MarkStack {
    fn new(head: KRef) -> Self {
        // C++ starts root enumeration with a null head. On the Rust side the
        // bottom link must be non-null to mark the first object as visited.
        Self {
            head: if head.is_null() { END } else { head },
        }
    }

    // Count nonempty root slots, even if several refer to the same object.
    // Only heap objects have a mark word. Scan tagged roots in place.
    #[inline]
    unsafe fn scan_roots(&mut self, slots: *const KRef, count: usize) -> u64 {
        let mut roots = 0;
        for i in 0..count {
            let object = slots.add(i).read();
            if object.addr() <= 1 {
                continue;
            }
            roots += 1;
            let meta = (&*object.cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
            if meta.addr() & TAG_MASK == 0 {
                self.enqueue_heap(object, meta, None);
            } else {
                let untagged = meta.map_addr(|addr| addr & !TAG_MASK);
                let info = untagged.cast::<*const TypeInfo>().read();
                self.trace(object, info, None);
            }
        }
        roots
    }

    #[inline]
    unsafe fn visit(&mut self, object: KRef, marked: Option<&mut u64>) {
        if object.addr() <= 1 {
            return;
        }
        // Stack and permanent objects are scanned directly by the root visitor.
        let header = &*object.cast::<AtomicPtr<u8>>();
        let meta = header.load(Ordering::Acquire);
        if meta.addr() & TAG_MASK == 0 {
            self.enqueue_heap(object, meta, marked);
        }
    }

    #[inline]
    unsafe fn enqueue_heap(&mut self, object: KRef, meta: KRef, marked: Option<&mut u64>) {
        let link = link(object);
        if !link.load(Ordering::Relaxed).is_null() {
            return;
        }
        // Root enumeration has no mark scope yet. Once draining, finish leaf
        // objects on first contact instead of revisiting them via the stack.
        // ExtraObjectData can keep a weak wrapper alive even for leaf types.
        if let Some(marked) = marked {
            let info = meta.cast::<*const TypeInfo>().read();
            if meta.cast_const() == info.cast() && (*info).obj_offsets_count == 0 {
                *marked += claim(link, END) as u64;
                return;
            }
        }
        if claim(link, self.head) {
            self.head = object;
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
        } else {
            let offsets = (*info).obj_offsets;
            for index in 0..count as usize {
                let offset = offsets.add(index).read() as usize;
                let field = (*object.add(offset).cast::<AtomicPtr<u8>>()).load(Ordering::Acquire);
                self.visit(field, marked.as_deref_mut());
            }
        }
    }

    unsafe fn drain(&mut self, weak_ref: unsafe extern "C" fn(KRef) -> KRef) -> u64 {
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
                self.visit(weak_ref(meta), Some(&mut marked));
            }
        }
        marked
    }
}

// The GC thread owns the head and snapshots thread roots under suspension.
// Drain may run concurrently. RTTI, array lengths and allocations remain
// valid throughout marking, but all reference fields can be overwritten.
#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_scanThread(
    head: &mut KRef,
    mut frame: *const Frame,
    tls: *const KRef,
    tls_size: usize,
) -> ThreadRootCounts {
    let mut stack = MarkStack::new(*head);
    let mut stack_roots = 0;
    while !frame.is_null() {
        // FrameOverlay::count includes the overlay itself. Parameter slots
        // are already rooted by the caller and can contain stale references.
        let first = FRAME_WORDS + (*frame).parameters as usize;
        let count = (*frame).count as usize;
        if first < count {
            stack_roots += stack.scan_roots(frame.cast::<KRef>().add(first), count - first);
        }
        frame = (*frame).previous;
    }
    let tls_roots = stack.scan_roots(tls, tls_size);
    *head = stack.head;
    ThreadRootCounts {
        stack: stack_roots,
        tls: tls_roots,
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_enqueue(head: &mut KRef, object: KRef) {
    let mut stack = MarkStack::new(*head);
    stack.visit(object, None);
    *head = stack.head;
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_trace(head: &mut KRef, object: KRef, info: *const TypeInfo) {
    let mut stack = MarkStack::new(*head);
    stack.trace(object, info, None);
    *head = stack.head;
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_rust_gc_drain(
    head: KRef,
    weak_ref: unsafe extern "C" fn(KRef) -> KRef,
) -> u64 {
    MarkStack::new(head).drain(weak_ref)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::vec;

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

    // Test metadata consists of a type followed by the weak wrapper.
    unsafe extern "C" fn weak_ref(meta: KRef) -> KRef {
        meta.cast::<KRef>().add(1).read()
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
        let mut head = ptr::null_mut();
        unsafe {
            let counts =
                Kotlin_rust_gc_scanThread(&mut head, inner.frame(), tls.as_ptr(), tls.len());
            assert_eq!((counts.stack, counts.tls), (3, 3));
            let counts = Kotlin_rust_gc_scanThread(&mut head, ptr::null(), ptr::null(), 0);
            assert_eq!((counts.stack, counts.tls), (0, 0));
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 3);
        }
        assert!(parameter.link.is_null());
        assert!(stack.link.is_null());
        assert!(permanent.link.is_null());
        assert!(!shared.link.is_null());
        assert!(!stack_child.link.is_null());
        assert!(!tls_child.link.is_null());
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
            Kotlin_rust_gc_enqueue(&mut head, root);
            Kotlin_rust_gc_enqueue(&mut head, root);
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), nodes.len() as u64);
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
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 0);
            Kotlin_rust_gc_trace(&mut head, permanent.object(), &info);
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 1);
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
            Kotlin_rust_gc_enqueue(&mut head, ptr::addr_of_mut!(array.header).cast());
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 2);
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
            Kotlin_rust_gc_enqueue(&mut head, ptr::addr_of_mut!(array.header).cast());
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 1);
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
        let mut metadata = [ty, wrapper.object()];
        let mut owner = Node::new(metadata.as_mut_ptr().cast());
        wrapper.scalar = owner.object();
        root.first = owner.object();
        let mut head = ptr::null_mut();
        unsafe {
            Kotlin_rust_gc_enqueue(&mut head, wrapper.object());
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 1);
            assert!(owner.link.is_null());
            wrapper.link = ptr::null_mut();
            head = ptr::null_mut();
            Kotlin_rust_gc_enqueue(&mut head, root.object());
            assert_eq!(Kotlin_rust_gc_drain(head, weak_ref), 3);
        }
        assert!(!wrapper.link.is_null());
    }
}
