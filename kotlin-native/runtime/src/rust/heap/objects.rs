/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Object and metadata lifetime. C++ sees trivial, layout-checked views of
//! these words. Keep the collector link immediately before the object and
//! the finalizer queue link immediately before the optional metadata.

use super::sweep::{extra_size, flags, weak_or_base, FINALIZED, HAS_FINALIZER, SWEEPABLE};
use super::{allocate, Mutator};
use crate::{gc, ArrayHeader, KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::*};

const WORD: usize = size_of::<KRef>();
const WEAK: usize = 1;

extern "C" {
    fn abort() -> !;
    fn Kotlin_Rust_currentMutator() -> *mut u8;
    #[cfg(not(test))]
    fn Kotlin_Rust_invalidMetadata(object: KRef) -> !;
}

#[cfg(test)]
unsafe fn Kotlin_Rust_invalidMetadata(_: KRef) -> ! {
    abort()
}

#[inline(always)]
pub(crate) unsafe fn current_mutator() -> *mut Mutator {
    // The target runtime inlines its compiler TLS load at link time.
    Kotlin_Rust_currentMutator().cast()
}

#[inline(always)]
fn object_size(payload: usize) -> usize {
    WORD + ((payload + WORD - 1) & !(WORD - 1))
}

#[inline(always)]
fn array_size(size: i32, count: u32) -> usize {
    // TypeInfo encodes element width as a negative i32. Even for a full
    // u32 count, the product fits in usize on supported 64-bit targets.
    let width = size.unsigned_abs() as usize;
    let header = (size_of::<ArrayHeader>() + width - 1) & !(width - 1);
    object_size(header + width * count as usize)
}

#[inline]
pub(super) unsafe fn allocated_size(object: KRef, size: i32) -> usize {
    if size < 0 {
        array_size(size, (*object.cast::<ArrayHeader>()).count)
    } else {
        object_size(size as usize)
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_allocatedSize(object: KRef) -> usize {
    allocated_size(object, (*crate::memory::type_info(object)).instance_size)
}

// Every slot is fully zeroed before allocation, including recycled runs.
// The caller installs the allocation barrier before the release fence and
// publication to the caller's root slot. Shared C++ callers use ObjectOps.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_newObject(mutator: &mut Mutator, info: *const TypeInfo) -> KRef {
    new_object(mutator, info)
}

#[inline(always)]
pub(crate) unsafe fn new_object(mutator: &mut Mutator, info: *const TypeInfo) -> KRef {
    let size = (*info).instance_size;
    if size < WORD as i32 {
        abort();
    }
    let slot = allocate(mutator, object_size(size as usize), false);
    let object = slot.add(WORD);
    let header = if (*info).flags & HAS_FINALIZER == 0 {
        info.cast_mut().cast()
    } else {
        allocate_extra(mutator, object, info)
    };
    object.cast::<KRef>().write(header);
    object
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_newArray(
    mutator: &mut Mutator,
    info: *const TypeInfo,
    count: u32,
) -> KRef {
    new_array(mutator, info, count)
}

#[inline(always)]
pub(crate) unsafe fn new_array(mutator: &mut Mutator, info: *const TypeInfo, count: u32) -> KRef {
    let size = (*info).instance_size;
    if size >= 0 {
        abort();
    }
    let slot = allocate(mutator, array_size(size, count), false);
    let array = slot.add(WORD);
    array.cast::<KRef>().write(info.cast_mut().cast());
    (*array.cast::<ArrayHeader>()).count = count;
    array
}

#[export_name = "Kotlin_Rust_newExtra"]
unsafe extern "C" fn allocate_extra(
    mutator: &mut Mutator,
    object: KRef,
    info: *const TypeInfo,
) -> KRef {
    let cell = allocate(mutator, WORD + extra_size(), true);
    let meta = cell.add(WORD);
    // Keep the type word atomic for ObjHeader::type_info's relaxed load.
    // Flags, optional association and queue link start at zero.
    AtomicPtr::from_ptr(meta.cast::<*mut TypeInfo>()).store(info.cast_mut(), Release);
    weak_or_base(meta).store(object, Relaxed);
    meta
}

#[inline]
unsafe fn as_metadata(header: KRef) -> Option<KRef> {
    let untagged = header.map_addr(|address| address & !gc::TAG_MASK);
    // A direct TypeInfo points to itself. Installed metadata points to its type.
    (untagged.cast::<KRef>().read() != untagged).then_some(untagged)
}

#[cfg(any(target_vendor = "apple", test))]
#[inline]
pub(crate) unsafe fn metadata(object: KRef) -> Option<KRef> {
    as_metadata(AtomicPtr::from_ptr(object.cast()).load(Acquire))
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_discardExtra(meta: KRef) {
    // This cell lost the installation race and was never visible to readers.
    flags(meta).fetch_or(SWEEPABLE, Release);
}

#[inline]
unsafe fn publish_extra(object: KRef, expected: KRef, candidate: KRef) -> KRef {
    match AtomicPtr::from_ptr(object.cast()).compare_exchange(expected, candidate, AcqRel, Acquire)
    {
        Ok(_) => candidate,
        Err(winner) => {
            Kotlin_Rust_discardExtra(candidate);
            winner
        }
    }
}

#[export_name = "Kotlin_Rust_installExtra"]
unsafe extern "C" fn install(object: KRef) -> KRef {
    let header = AtomicPtr::from_ptr(object.cast::<KRef>()).load(Acquire);
    if let Some(meta) = as_metadata(header) {
        return meta;
    }
    if header.addr() & gc::TAG_MASK != 0 {
        Kotlin_Rust_invalidMetadata(object);
    }
    let candidate = allocate_extra(&mut *current_mutator(), object, header.cast());
    publish_extra(object, header, candidate)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_weakWrapper(meta: KRef) -> KRef {
    super::sweep::weak_wrapper(meta)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_installWeak(meta: KRef, object: KRef, wrapper: KRef) -> KRef {
    // Each contender already owns a rooted wrapper. Publish the winner's
    // fully initialized weak handle and opaque back pointer together.
    let tagged = wrapper.map_addr(|address| address | WEAK);
    match weak_or_base(meta).compare_exchange(object, tagged, SeqCst, SeqCst) {
        Ok(_) => wrapper,
        Err(winner) => winner.map_addr(|address| address & !WEAK),
    }
}

#[inline]
unsafe fn regular_weak(
    object: KRef,
    meta: KRef,
    slot: *mut KRef,
    construct: impl FnOnce(*mut KRef),
) -> KRef {
    let mut wrapper = super::sweep::weak_wrapper(meta);
    if wrapper.is_null() {
        // The Kotlin constructor writes its result into the caller's root
        // slot. No suspension point intervenes between its return and the
        // CAS. On failure replace the temporary root with the winner.
        construct(slot);
        wrapper = Kotlin_Rust_installWeak(meta, object, slot.read());
    }
    crate::memory::UpdateReturnRef(slot, wrapper);
    wrapper
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_regularWeak(object: KRef, slot: *mut KRef) -> KRef {
    struct Arguments {
        object: KRef,
        slot: *mut KRef,
    }

    unsafe extern "C-unwind" fn construct(raw: KRef) {
        extern "C-unwind" {
            fn makeRegularWeakReferenceImpl(object: KRef, opaque: KRef, slot: *mut KRef) -> KRef;
        }
        let args = &*raw.cast::<Arguments>();
        makeRegularWeakReferenceImpl(args.object, args.object, args.slot);
    }

    regular_weak(object, install(object), slot, |slot| {
        // Preserve the noexcept boundary of createRegularWeakReferenceImpl.
        let mut args = Arguments { object, slot };
        crate::exceptions::invoke_noexcept(construct, (&raw mut args).cast());
    })
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_extraBase(meta: KRef) -> KRef {
    let edge = weak_or_base(meta).load(Acquire);
    if edge.addr() & WEAK == 0 {
        edge
    } else {
        let wrapper = edge.map_addr(|address| address & !WEAK);
        // RegularWeakReferenceImpl.referred is an opaque pointer at word two.
        wrapper.cast::<KRef>().add(2).read()
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_clearWeak(meta: KRef) {
    weak_or_base(meta).store(Kotlin_Rust_extraBase(meta), SeqCst);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_unlinkExtra(meta: KRef) {
    // Requires exclusive ownership and a cleared weak slot.
    let object = weak_or_base(meta).swap(ptr::null_mut(), SeqCst);
    if object.is_null() || object.addr() & WEAK != 0 {
        Kotlin_Rust_invalidMetadata(object);
    }
    AtomicPtr::from_ptr(object.cast::<KRef>()).store(meta.cast::<KRef>().read(), Release);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_destroyExtra(meta: KRef) {
    #[cfg(all(target_vendor = "apple", not(test)))]
    crate::interop::apple::release_associated(meta);
    // A non-null edge still belongs to a body, even if the weak wrapper
    // is already dead. Never follow it here.
    let state = if weak_or_base(meta).load(Acquire).is_null() {
        SWEEPABLE
    } else {
        FINALIZED
    };
    flags(meta).fetch_or(state, Release);
}

#[cfg(all(target_vendor = "apple", not(test)))]
pub(crate) use apple::set_associated;

#[cfg(all(target_vendor = "apple", not(test)))]
mod apple {
    use super::*;
    use core::ffi::c_void;
    type ObjC = *mut c_void;
    extern "C" {
        fn pthread_main_np() -> i32;
    }

    unsafe fn slot<'a>(meta: KRef) -> &'a AtomicPtr<c_void> {
        AtomicPtr::from_ptr(meta.cast::<ObjC>().add(2))
    }

    #[inline]
    unsafe fn mark_main(meta: KRef) {
        if pthread_main_np() == 1 {
            flags(meta).fetch_or(super::super::sweep::RELEASE_ON_MAIN, SeqCst);
        }
    }

    #[export_name = "Kotlin_Rust_setAssociated"]
    pub(crate) unsafe extern "C" fn set_associated(object: KRef, value: ObjC) {
        let meta = install(object);
        mark_main(meta);
        slot(meta).store(value, Release);
    }

    #[no_mangle]
    unsafe extern "C" fn Kotlin_Rust_casAssociated(
        object: KRef,
        expected: ObjC,
        value: ObjC,
    ) -> ObjC {
        let meta = install(object);
        match slot(meta).compare_exchange(expected, value, SeqCst, SeqCst) {
            Ok(previous) => {
                mark_main(meta);
                previous
            }
            Err(actual) => actual,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::heap::{create, destroy, prepare, reset_mutator, sweep::sweep_extra};

    extern "C" fn ignore(_: usize) {}

    fn info(size: i32) -> TypeInfo {
        let mut ty: TypeInfo = unsafe { core::mem::zeroed() };
        ty.instance_size = size;
        ty
    }

    #[test]
    fn allocation_uses_the_logical_object_size_and_installs_finalizer_metadata() {
        unsafe {
            let heap = create(ignore);
            let mut mutator = Mutator::new(heap);
            let mut plain = info(13);
            plain.type_info = ptr::from_ref(&plain);
            let object = new_object(&mut mutator, &plain);
            assert!(metadata(object).is_none());
            assert_eq!(Kotlin_Rust_allocatedSize(object), 24);
            assert_eq!(object.add(WORD).read(), 0);

            let mut finalizable = info(16);
            finalizable.type_info = ptr::from_ref(&finalizable);
            finalizable.flags = HAS_FINALIZER;
            let eager = new_object(&mut mutator, &finalizable);
            let meta = metadata(eager).unwrap();
            assert_eq!(Kotlin_Rust_extraBase(meta), eager);
            assert!(ptr::eq(crate::memory::type_info(eager), &finalizable));
            assert_eq!(flags(meta).load(Relaxed), 0);
            assert!(Kotlin_Rust_weakWrapper(meta).is_null());

            for (width, expected) in [(1, 32), (2, 32), (4, 40), (8, 48)] {
                let mut ty = info(-width);
                ty.type_info = ptr::from_ref(&ty);
                let array = new_array(&mut mutator, &ty, 3);
                assert_eq!((*array.cast::<ArrayHeader>()).count, 3);
                assert_eq!(Kotlin_Rust_allocatedSize(array), expected);
                assert_eq!(array.add(size_of::<ArrayHeader>()).read(), 0);
            }
            destroy(heap);
        }
    }

    #[test]
    fn competing_installations_keep_one_weak_wrapper_and_recycle_the_losing_cell() {
        unsafe {
            let heap = create(ignore);
            let mut mutator = Mutator::new(heap);
            let mut ty = info(8);
            ty.type_info = ptr::from_ref(&ty);
            let expected = ptr::from_mut(&mut ty).cast::<u8>();
            let mut header = expected;
            let object = ptr::from_mut(&mut header).cast::<u8>();
            let winner = allocate_extra(&mut mutator, object, &ty);
            let loser = allocate_extra(&mut mutator, object, &ty);
            assert_eq!(publish_extra(object, expected, winner), winner);
            assert_eq!(publish_extra(object, expected, loser), winner);
            assert_eq!(metadata(object), Some(winner));

            let mut words = [ptr::null_mut(), ptr::null_mut(), object];
            let wrapper = words.as_mut_ptr().cast();
            let mut other = words;
            let mut slot = ptr::null_mut();
            let result = regular_weak(object, winner, &mut slot, |out| {
                // A competing constructor wins while this one is running.
                assert_eq!(Kotlin_Rust_installWeak(winner, object, wrapper), wrapper);
                out.write(other.as_mut_ptr().cast());
            });
            assert_eq!(result, wrapper);
            assert_eq!(slot, wrapper);
            slot = ptr::null_mut();
            let cached = regular_weak(object, winner, &mut slot, |_| panic!("already installed"));
            assert_eq!(cached, wrapper);
            assert_eq!(slot, wrapper);
            assert_eq!(Kotlin_Rust_weakWrapper(winner), wrapper);
            assert_eq!(Kotlin_Rust_extraBase(winner), object);
            Kotlin_Rust_clearWeak(winner);
            assert!(Kotlin_Rust_weakWrapper(winner).is_null());
            assert_eq!(Kotlin_Rust_extraBase(winner), object);

            reset_mutator(&mut mutator);
            prepare(&*heap);
            let stats = sweep_extra(&*heap);
            assert_eq!((stats.kept, stats.swept), (1, 1));
            Kotlin_Rust_unlinkExtra(winner);
            assert!(metadata(object).is_none());
            Kotlin_Rust_destroyExtra(winner);
            prepare(&*heap);
            let stats = sweep_extra(&*heap);
            assert_eq!((stats.kept, stats.swept), (0, 1));
            destroy(heap);
        }
    }
}
