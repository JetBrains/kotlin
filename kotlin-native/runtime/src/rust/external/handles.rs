/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Raw ExternalRCRef and stable-pointer ABI. Permanent objects carry their
//! own address with bit zero set. Heap handles point into a registered chain.
use super::{allocate, dispose, global_head, release_any, retain, Chain, Node};
use crate::{gc, memory::UpdateReturnRef, runtime, KRef};
use core::ptr;
use core::sync::atomic::{
    AtomicPtr,
    Ordering::{Relaxed, Release},
};

extern "C" {
    static Kotlin_runtimeAssertsMode: i32;
    fn Kotlin_Rust_checkExternal(operation: *const core::ffi::c_char, handle: KRef, count: i32);
    fn Kotlin_Rust_standaloneRefs() -> *mut Chain;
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
    if Kotlin_runtimeAssertsMode != 0 && header.addr() & gc::TAG_MASK == 3 {
        Kotlin_Rust_checkExternal(c"stack reference".as_ptr(), object, count);
    }
    // C++ tests may attach directly to the thread registry with no
    // Kotlin runtime binding. Only this cold path needs a TLS lookup in C++.
    let queue = match runtime::attached_refs().as_mut() {
        Some(queue) => queue,
        None => &mut *standalone_queue(),
    };
    allocate(queue, global_head(), object, count).cast()
}

#[cold]
#[inline(never)]
unsafe fn standalone_queue() -> *mut Chain {
    Kotlin_Rust_standaloneRefs()
}

#[inline]
fn is_node(handle: KRef) -> bool {
    !handle.is_null() && handle.addr() & 1 == 0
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
        release_any(node)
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
    dispose(node);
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
        let count = retain(handle.cast());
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
pub(crate) unsafe extern "C" fn Kotlin_Rust_refTarget(handle: KRef) -> KRef {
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

// Type queries can run in native state when the caller holds a strong
// reference or otherwise keeps the object alive.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_refTypeInfo(handle: KRef) -> *const crate::TypeInfo {
    if handle.is_null() {
        return ptr::null();
    }
    let object = if is_node(handle) {
        let node = handle.cast::<Node>();
        let object = (*node).object.load(Relaxed);
        if Kotlin_runtimeAssertsMode != 0 {
            let count = (*node).count.load(Relaxed);
            if count < 0 || object.is_null() {
                Kotlin_Rust_checkExternal(c"type query".as_ptr(), handle, count);
            }
        }
        object
    } else {
        handle.map_addr(|address| address & !1)
    };
    crate::memory::type_info(object)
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
pub(crate) unsafe extern "C" fn CreateStablePointer(object: KRef) -> KRef {
    create(object, 1)
}

#[no_mangle]
pub(crate) unsafe extern "C" fn DisposeStablePointer(handle: KRef) {
    if is_node(handle) {
        release_node::<false>(handle);
        dispose_node(handle);
    }
}

#[no_mangle]
unsafe extern "C" fn DerefStablePointer(handle: KRef, slot: *mut KRef) -> KRef {
    Kotlin_native_internal_ref_dereferenceExternalRCRef(handle, slot)
}
