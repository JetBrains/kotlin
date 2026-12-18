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
    fn Kotlin_Rust_frameMismatch(expected: *mut Frame, current: *mut Frame);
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
    allocate_array(info, count as u32, slot)
}

// Internal callers with a validated length and a known type can fold
// element width and header alignment while sharing the publication path.
#[inline(always)]
pub(crate) unsafe fn allocate_array(info: *const u8, count: u32, slot: *mut KRef) -> KRef {
    let array = objects::new_array(&mut *objects::current_mutator(), info.cast(), count);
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

#[inline(always)]
unsafe fn check_frame(expected: *mut Frame, top: *mut *mut Frame) {
    if gc::threads::checked() {
        let current = top.read();
        if current != expected {
            Kotlin_Rust_frameMismatch(expected, current);
        }
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn getCurrentFrame() -> *mut Frame {
    gc::threads::current_frame().read()
}

#[no_mangle]
pub(crate) unsafe extern "C" fn SetCurrentFrame(frame: *mut Frame) {
    gc::threads::current_frame().write(frame);
}

#[no_mangle]
unsafe extern "C" fn CheckCurrentFrame(frame: *mut Frame) {
    if gc::threads::checked() {
        check_frame(frame, gc::threads::current_frame());
    }
}

// The collector reads this chain only after the suspension handshake.
// Resolve the compiler TLS slot once and publish a complete header.
#[no_mangle]
unsafe extern "C" fn EnterFrame(start: *mut Frame, parameters: i32, count: i32) {
    let top = gc::threads::current_frame();
    start.write(Frame {
        previous: top.read(),
        parameters,
        count,
    });
    top.write(start);
}

#[no_mangle]
unsafe extern "C" fn LeaveFrame(start: *mut Frame, _parameters: i32, _count: i32) {
    let top = gc::threads::current_frame();
    check_frame(start, top);
    top.write((*start).previous);
}

/// Run on an attached, runnable thread. The callback may use the slot only
/// until it returns or unwinds, and must leave the shadow stack balanced.
#[cfg(not(test))]
pub(crate) unsafe fn with_object_slot<T>(body: impl FnOnce(*mut KRef) -> T) -> T {
    use core::{cell::UnsafeCell, mem::MaybeUninit, pin::pin};

    // Match Memory.h's ObjHolder. The slot count includes the frame header.
    #[repr(C)]
    struct Holder {
        frame: MaybeUninit<Frame>,
        object: KRef,
    }
    const WORDS: i32 = (size_of::<Holder>() / size_of::<KRef>()) as i32;

    struct Registered(*mut Frame);
    impl Drop for Registered {
        fn drop(&mut self) {
            unsafe { LeaveFrame(self.0, 0, WORDS) }
        }
    }

    // The GC can read the slot at a safepoint. Keep the guard separate so
    // its destructor borrows only the pointer, never the registered storage.
    let holder = pin!(UnsafeCell::new(Holder {
        frame: MaybeUninit::uninit(),
        object: ptr::null_mut(),
    }));
    let raw = holder.get();
    let frame = raw.cast::<Frame>();
    EnterFrame(frame, 0, WORDS);
    let _guard = Registered(frame);
    body(&raw mut (*raw).object)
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
