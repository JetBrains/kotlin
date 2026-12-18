/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Raw ExternalRCRef and stable-pointer ABI. Permanent objects carry their
//! own address with bit zero set. Heap handles point into a registered chain.
use super::{
    Kotlin_Rust_rcAllocate, Kotlin_Rust_rcDispose, Kotlin_Rust_rcRelease, Kotlin_Rust_rcRetain,
    Node,
};
use crate::{gc, memory::UpdateReturnRef, runtime, KRef};
use core::ptr;
use core::sync::atomic::{
    AtomicPtr,
    Ordering::{Relaxed, Release},
};

extern "C" {
    static Kotlin_runtimeAssertsMode: i32;
    fn Kotlin_Rust_checkExternal(operation: *const core::ffi::c_char, handle: KRef, count: i32);
    fn Kotlin_Rust_newExternal(storage: *mut Node, object: KRef, count: i32) -> *mut Node;
    fn Kotlin_Rust_externalHead() -> *mut Node;
}

#[inline]
unsafe fn assert_runnable() {
    if Kotlin_runtimeAssertsMode != 0 {
        Kotlin_Rust_checkExternal(ptr::null(), ptr::null_mut(), 0);
    }
}

#[inline]
unsafe fn create(object: KRef, count: i32) -> KRef {
    assert_runnable();
    if object.is_null() {
        return object;
    }
    let header = AtomicPtr::<u8>::from_ptr(object.cast()).load(Relaxed);
    if header.addr() & gc::TAG_MASK == 1 {
        return object.map_addr(|address| address | 1);
    }
    // A standalone ThreadRegistry client can have a local queue without a
    // Kotlin runtime. Use its constructor path only when there is no binding.
    let storage = match runtime::attached_refs().as_mut() {
        Some(queue) => Kotlin_Rust_rcAllocate(queue),
        None => return standalone(object, count),
    };
    Kotlin_Rust_newExternal(storage, object, count).cast()
}

#[cold]
#[inline(never)]
unsafe fn standalone(object: KRef, count: i32) -> KRef {
    Kotlin_Rust_newExternal(ptr::null_mut(), object, count).cast()
}

#[inline]
fn is_node(handle: KRef) -> bool {
    !handle.is_null() && handle.addr() & 1 == 0
}

extern "C" fn head() -> *mut Node {
    unsafe { Kotlin_Rust_externalHead() }
}

#[inline]
unsafe fn release_node<const FROM_KOTLIN: bool>(handle: KRef) {
    let node = handle.cast::<Node>();
    let count = if FROM_KOTLIN {
        // The @GCUnsafeCall entry executes in runnable state. A new mark
        // phase cannot start until this thread reaches its next safepoint.
        // In the common case use one atomic decrement without probing TLS.
        assert_runnable();
        if gc::marking() {
            super::release(node, || true)
        } else {
            (*node).count.fetch_sub(1, Release)
        }
    } else {
        // C export, Swift and exception_ptr destruction have no such guarantee.
        Kotlin_Rust_rcRelease(node)
    };
    if Kotlin_runtimeAssertsMode != 0 && count <= 0 {
        Kotlin_Rust_checkExternal(c"release".as_ptr(), handle, count);
    }
}

#[inline]
unsafe fn dispose_node(handle: KRef) {
    let node = handle.cast::<Node>();
    if Kotlin_runtimeAssertsMode != 0 {
        let count = (*node).count.load(Relaxed);
        // A retain from ObjC dealloc is legal after the referent was cleared.
        if count < 0 || (count > 0 && !(*node).object.load(Relaxed).is_null()) {
            Kotlin_Rust_checkExternal(c"dispose".as_ptr(), handle, count);
        }
    }
    Kotlin_Rust_rcDispose(node);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_createRetainedExternalRCRef(object: KRef) -> KRef {
    create(object, 1)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_createUnretainedExternalRCRef(
    object: KRef,
) -> KRef {
    create(object, 0)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_retainExternalRCRef(handle: KRef) {
    if is_node(handle) {
        let count = Kotlin_Rust_rcRetain(handle.cast(), head);
        if Kotlin_runtimeAssertsMode != 0 && count < 0 {
            Kotlin_Rust_checkExternal(c"retain".as_ptr(), handle, count);
        }
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_releaseExternalRCRef(handle: KRef) {
    if is_node(handle) {
        release_node::<true>(handle);
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_native_internal_ref_disposeExternalRCRef(handle: KRef) {
    if is_node(handle) {
        dispose_node(handle);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_refTarget(handle: KRef) -> KRef {
    assert_runnable();
    if !is_node(handle) {
        return handle.map_addr(|address| address & !1);
    }
    let node = handle.cast::<Node>();
    if Kotlin_runtimeAssertsMode != 0 {
        let count = (*node).count.load(Relaxed);
        if count < 0 {
            Kotlin_Rust_checkExternal(c"dereference".as_ptr(), handle, count);
        }
    }
    (*node).object.load(Relaxed)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_dereferenceExternalRCRef(
    handle: KRef,
    slot: *mut KRef,
) -> KRef {
    let object = Kotlin_Rust_refTarget(handle);
    UpdateReturnRef(slot, object);
    object
}

#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_ref_dereferenceExternalRCRefOrNull(
    handle: KRef,
    slot: *mut KRef,
) -> KRef {
    let mut object = Kotlin_Rust_refTarget(handle);
    // Keep the promotion and return-slot store in one runnable interval.
    if gc::is_concurrent() && is_node(handle) {
        object = gc::weak_read(object);
    }
    UpdateReturnRef(slot, object);
    object
}

#[no_mangle]
unsafe extern "C" fn Kotlin_mm_createRetainedExternalRCRef(object: KRef) -> KRef {
    create(object, 1)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_mm_releaseExternalRCRef(handle: KRef) {
    if is_node(handle) {
        release_node::<false>(handle);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_mm_disposeExternalRCRef(handle: KRef) {
    Kotlin_native_internal_ref_disposeExternalRCRef(handle);
}

#[no_mangle]
unsafe extern "C" fn CreateStablePointer(object: KRef) -> KRef {
    create(object, 1)
}

#[no_mangle]
unsafe extern "C" fn DisposeStablePointer(handle: KRef) {
    if is_node(handle) {
        release_node::<false>(handle);
        dispose_node(handle);
    }
}

#[no_mangle]
unsafe extern "C" fn DerefStablePointer(handle: KRef, slot: *mut KRef) -> KRef {
    Kotlin_native_internal_ref_dereferenceExternalRCRef(handle, slot)
}
