/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Mutator operations for a non-moving heap. Stack slots are captured at
//! safepoints. A concurrent marker also needs overwritten heap references.
use crate::{arrays, gc, heap::objects, ArrayHeader, KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{fence, AtomicPtr, Ordering::*};

#[repr(C)]
pub(crate) struct Frame {
    pub(crate) previous: *mut Frame,
    pub(crate) parameters: i32,
    pub(crate) count: i32,
}

extern "C" {
    fn getCurrentFrame() -> *mut Frame;
    fn SetCurrentFrame(frame: *mut Frame);
    fn CheckCurrentFrame(frame: *mut Frame);
}

extern "C-unwind" {
    fn ThrowIllegalArgumentException() -> !;
}

#[inline(always)]
unsafe fn publish(obj: KRef, slot: *mut KRef) -> KRef {
    gc::on_allocation(obj);
    // Match ObjectOps.cpp, including publication of the class header (KT-58995).
    fence(Release);
    UpdateReturnRef(slot, obj);
    obj
}

#[no_mangle]
pub(crate) unsafe extern "C" fn AllocInstance(info: *const u8, slot: *mut KRef) -> KRef {
    let object = objects::new_object(&mut *objects::current_mutator(), info.cast());
    publish(object, slot)
}

#[no_mangle]
pub(crate) unsafe extern "C-unwind" fn AllocArrayInstance(
    info: *const u8,
    count: i32,
    slot: *mut KRef,
) -> KRef {
    if count < 0 {
        ThrowIllegalArgumentException();
    }
    let array = objects::new_array(&mut *objects::current_mutator(), info.cast(), count as u32);
    publish(array, slot)
}

#[inline(always)]
pub(crate) unsafe fn type_info(obj: KRef) -> *const TypeInfo {
    // The first word points either to self-referencing TypeInfo or to a
    // MetaObjHeader published by another mutator. Both start with TypeInfo*.
    let tagged = AtomicPtr::from_ptr(obj.cast::<KRef>()).load(Acquire);
    tagged
        .map_addr(|addr| addr & !3)
        .cast::<*const TypeInfo>()
        .read()
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_Any_getTypeInfo(obj: KRef) -> *const u8 {
    type_info(obj).cast()
}

#[no_mangle]
unsafe extern "C" fn ZeroStackRef(location: *mut KRef) {
    location.write(ptr::null_mut());
}

#[no_mangle]
unsafe extern "C" fn UpdateStackRef(location: *mut KRef, obj: KRef) {
    location.write(obj);
}

#[no_mangle]
pub(crate) unsafe extern "C" fn UpdateReturnRef(slot: *mut KRef, obj: KRef) {
    slot.write(obj);
}

#[no_mangle]
unsafe extern "C" fn ZeroHeapRef(location: *mut KRef) {
    UpdateHeapRef(location, ptr::null_mut());
}

#[no_mangle]
unsafe extern "C" fn ZeroArrayRefs(array: *mut ArrayHeader) {
    let data = arrays::data::<KRef>(array.cast());
    let count = (*array).count as usize;
    gc::remember_range(array.cast(), data, count);
    for i in 0..count {
        AtomicPtr::from_ptr(data.add(i)).store(ptr::null_mut(), Relaxed);
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn UpdateHeapRef(location: *mut KRef, obj: KRef) {
    let cell = AtomicPtr::from_ptr(location);
    if gc::marking() {
        gc::remember(cell.load(Acquire));
        // Publish the deletion barrier before the marker sees the new edge.
        cell.store(obj, Release);
    } else {
        cell.store(obj, Relaxed);
    }
}

#[no_mangle]
unsafe extern "C" fn UpdateVolatileHeapRef(location: *mut KRef, obj: KRef) {
    if gc::marking() {
        gc::remember(AtomicPtr::from_ptr(location).load(Acquire));
    }
    AtomicPtr::from_ptr(location).store(obj, SeqCst);
}

#[no_mangle]
unsafe extern "C" fn CompareAndSetVolatileHeapRef(
    location: *mut KRef,
    expected: KRef,
    value: KRef,
) -> bool {
    // A successful CAS removes exactly expected. A failed one can only
    // conservatively retain a value the caller already holds.
    if gc::marking() {
        gc::remember(expected);
    }
    AtomicPtr::from_ptr(location)
        .compare_exchange(expected, value, SeqCst, SeqCst)
        .is_ok()
}

#[no_mangle]
unsafe extern "C" fn CompareAndSwapVolatileHeapRef(
    location: *mut KRef,
    expected: KRef,
    value: KRef,
    slot: *mut KRef,
) -> KRef {
    if gc::marking() {
        gc::remember(expected);
    }
    let actual =
        match AtomicPtr::from_ptr(location).compare_exchange(expected, value, SeqCst, SeqCst) {
            Ok(p) | Err(p) => p,
        };
    UpdateReturnRef(slot, actual);
    actual
}

#[no_mangle]
unsafe extern "C" fn GetAndSetVolatileHeapRef(
    location: *mut KRef,
    value: KRef,
    slot: *mut KRef,
) -> KRef {
    if gc::marking() {
        gc::remember(AtomicPtr::from_ptr(location).load(Acquire));
    }
    let old = AtomicPtr::from_ptr(location).swap(value, SeqCst);
    UpdateReturnRef(slot, old);
    old
}

#[no_mangle]
unsafe extern "C" fn EnterFrame(start: *mut Frame, parameters: i32, count: i32) {
    start.write(Frame {
        previous: getCurrentFrame(),
        parameters,
        count,
    });
    SetCurrentFrame(start);
}

#[no_mangle]
unsafe extern "C" fn LeaveFrame(start: *mut Frame, _parameters: i32, _count: i32) {
    CheckCurrentFrame(start);
    SetCurrentFrame((*start).previous);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn volatile_operations_return_and_root_previous_value() {
        let a = &mut 1u8 as KRef;
        let b = &mut 2u8 as KRef;
        let mut cell = a;
        let mut slot = ptr::null_mut();
        unsafe {
            assert_eq!(CompareAndSwapVolatileHeapRef(&mut cell, b, b, &mut slot), a);
            assert_eq!((cell, slot), (a, a));
            assert!(CompareAndSetVolatileHeapRef(&mut cell, a, b));
            assert_eq!(GetAndSetVolatileHeapRef(&mut cell, a, &mut slot), b);
            assert_eq!((cell, slot), (a, b));
            assert_eq!(CompareAndSwapVolatileHeapRef(&mut cell, a, b, &mut slot), a);
            assert_eq!((cell, slot), (b, a));
        }
    }
}
