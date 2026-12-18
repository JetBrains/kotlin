/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Objective-C references live at word two of ExtraObjectData on Apple.
//! ExtraObjectData.hpp and AllocatorImpl.cpp check this layout and flag bits.
//! Keep Objective-C pointers distinct from managed references. They are never
//! published as Kotlin roots and are owned until detach or finalization.

use crate::{
    heap::{objects::metadata, sweep},
    safepoint::{self, NATIVE},
    KRef,
};
use core::ffi::c_void;
use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicPtr, Ordering::*};

type ObjC = *mut c_void;

#[inline]
unsafe fn slot<'a>(meta: KRef) -> &'a AtomicPtr<c_void> {
    AtomicPtr::from_ptr(meta.cast::<ObjC>().add(2))
}

#[no_mangle]
unsafe extern "C" fn Kotlin_ObjCExport_GetAssociatedObject(object: KRef) -> ObjC {
    match metadata(object) {
        Some(meta) => slot(meta).load(Acquire),
        None => ptr::null_mut(),
    }
}

unsafe fn detach(object: KRef, on_main: impl FnOnce() -> bool) -> ObjC {
    let Some(meta) = metadata(object) else {
        return ptr::null_mut();
    };
    // Equivalent to retrying the strong CAS until the old value is null
    // or ours. Only the winning caller can release the returned reference.
    let old = slot(meta).swap(ptr::null_mut(), SeqCst);
    if !old.is_null() && on_main() {
        // Preserve ObjHeader::CasAssociatedObject's sticky flag on success.
        sweep::flags(meta).fetch_or(sweep::RELEASE_ON_MAIN, SeqCst);
    }
    old
}

// The state and ThreadData pointers are pinned for the caller's registration.
// Restoring RUNNABLE must poll a pending suspension even on a foreign unwind.
struct Native {
    state: *const AtomicI32,
    thread: *mut c_void,
    old: i32,
}

impl Native {
    #[inline]
    unsafe fn enter(state: *const AtomicI32, thread: *mut c_void) -> Self {
        let old = safepoint::Kotlin_Rust_setThreadState(state, NATIVE, thread);
        Self { state, thread, old }
    }
}

impl Drop for Native {
    #[inline]
    fn drop(&mut self) {
        unsafe {
            safepoint::Kotlin_Rust_setThreadState(self.state, self.old, self.thread);
        }
    }
}

#[cfg(not(test))]
pub(crate) use abi::{release_associated, with_pool, WorkerPool};

#[cfg(not(test))]
mod abi {
    use super::*;
    use crate::{
        exceptions::{invoke_noexcept, noexcept},
        TypeInfo,
    };
    use core::ffi::c_char;

    extern "C" {
        static Kotlin_ObjCExport_releaseAsAssociatedObjectSelector: ObjC;
        static Kotlin_ObjCExport_toKotlinSelector: ObjC;
        static Kotlin_runtimeAssertsMode: i32;
        static theForeignObjCObjectTypeInfo: *const TypeInfo;
        fn object_getClass(object: ObjC) -> ObjC;
        fn pthread_main_np() -> i32;
        fn Kotlin_RustObjC_assert(message: *const c_char);
        fn Kotlin_Rust_standaloneThreadState() -> *const AtomicI32;
    }

    // The exported Objective-C calls can run arbitrary code. Clang's native
    // exception personality runs the Rust guard's cleanup on a foreign unwind.
    extern "C-unwind" {
        fn objc_autoreleasePoolPush() -> ObjC;
        fn objc_autoreleasePoolPop(token: ObjC);
        fn objc_allocWithZone(class: ObjC) -> ObjC;
        fn objc_retain(object: ObjC) -> ObjC;
        fn objc_retainBlock(block: ObjC) -> ObjC;
        fn objc_retainAutoreleaseReturnValue(object: ObjC) -> ObjC;
        fn objc_release(object: ObjC);
        fn objc_autorelease(object: ObjC) -> ObjC;
        fn Kotlin_RustObjC_resolveConverter(info: *const TypeInfo) -> Converter;
        fn Kotlin_ObjCExport_getOrCreateTypeInfo(class: ObjC) -> *const TypeInfo;
        fn _Block_copy(block: ObjC) -> ObjC;
        fn objc_msgSend(object: ObjC, selector: ObjC);
    }

    #[inline]
    unsafe fn current_state() -> (*const AtomicI32, *mut c_void) {
        // A live Runtime with no state is starting up or tearing down. Do not
        // access compiler TLS then. Standalone ThreadRegistry clients don't
        // have a Runtime, so ask the registry only when there isn't one.
        crate::runtime::attached_thread_state()
            .unwrap_or_else(|| (Kotlin_Rust_standaloneThreadState(), ptr::null_mut()))
    }

    #[inline]
    unsafe fn native(reentrant: bool) -> Option<Native> {
        let (state, thread) = current_state();
        if state.is_null() {
            if !reentrant {
                Kotlin_RustObjC_assert(c"Expected a registered thread".as_ptr());
            }
            return None;
        }
        let guard = Native::enter(state, thread);
        if !reentrant && guard.old == NATIVE {
            Kotlin_RustObjC_assert(
                c"Illegal thread state switch. Old state: NATIVE. New state: NATIVE.".as_ptr(),
            );
        }
        Some(guard)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_autoreleasePoolPush() -> ObjC {
        objc_autoreleasePoolPush()
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_autoreleasePoolPop(token: ObjC) {
        let _guard = native(false);
        objc_autoreleasePoolPop(token);
    }

    // Each Worker job can unwind through the pool. Push and pop in native
    // state, and drain before reporting a Kotlin exception. Keep the same
    // no-throw boundary on pool operations as objc_support::AutoreleasePool.
    pub(crate) struct WorkerPool(ObjC);

    impl WorkerPool {
        pub(crate) unsafe fn push() -> Self {
            Self(noexcept(|| objc_autoreleasePoolPush()))
        }
    }

    impl Drop for WorkerPool {
        fn drop(&mut self) {
            unsafe { noexcept(|| objc_autoreleasePoolPop(self.0)) }
        }
    }

    // The finalizer worker and run loop already enter and leave in native
    // state. Pop can call back into Kotlin. Do not let an uncaught exception
    // escape the worker's no-throw boundary.
    pub(crate) unsafe fn with_pool(action: impl FnOnce()) {
        noexcept(|| {
            let token = objc_autoreleasePoolPush();
            action();
            objc_autoreleasePoolPop(token);
        });
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_allocWithZone(class: ObjC) -> ObjC {
        let _guard = native(false);
        objc_allocWithZone(class)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retain_inNative(object: ObjC) -> ObjC {
        let _guard = native(true);
        objc_retain(object)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retainBlock_inNative(block: ObjC) -> ObjC {
        let _guard = native(true);
        objc_retainBlock(block)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retainAutoreleaseReturnValue_inNative(
        object: ObjC,
    ) -> ObjC {
        let _guard = native(true);
        objc_retainAutoreleaseReturnValue(object)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_release_inNative(object: ObjC) {
        let _guard = native(true);
        objc_release(object);
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_Block_copy(block: ObjC) -> ObjC {
        _Block_copy(block)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_releaseAssociatedObject(object: ObjC) {
        if object.is_null() {
            Kotlin_RustObjC_assert(c"Kotlin_ObjCExport_releaseAssociatedObject(nullptr)".as_ptr());
            return;
        }
        let _guard = native(true);
        objc_msgSend(object, Kotlin_ObjCExport_releaseAsAssociatedObjectSelector);
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_detachObjCObject(object: KRef) {
        let old = detach(object, || pthread_main_np() == 1);
        if !old.is_null() {
            Kotlin_ObjCExport_releaseAssociatedObject(old);
        }
    }

    #[inline]
    unsafe fn assert_runnable() {
        if Kotlin_runtimeAssertsMode != 0 {
            let (state, _) = current_state();
            if state.is_null() || (*state).load(Relaxed) != safepoint::RUNNABLE {
                Kotlin_RustObjC_assert(c"Expected a runnable thread".as_ptr());
            }
        }
    }

    // ObjCExport.mm checks WritableTypeInfo's prefix. Compiled adapters can
    // populate this slot statically. Otherwise resolve the class and protocol
    // hierarchy once and publish its converter to other mutators.
    type Converter = unsafe extern "C-unwind" fn(KRef) -> ObjC;

    #[inline]
    unsafe fn to_objc<const RETAIN: bool>(object: KRef) -> ObjC {
        assert_runnable();
        if object.is_null() {
            return ptr::null_mut();
        }
        let associated = Kotlin_ObjCExport_GetAssociatedObject(object);
        if !associated.is_null() {
            return if RETAIN {
                Kotlin_objc_retain_inNative(associated)
            } else {
                associated
            };
        }
        let info = crate::memory::type_info(object);
        let cache = AtomicPtr::<()>::from_ptr((*info).writable_info.cast());
        let cached = cache.load(Acquire);
        let convert: Converter = if cached.is_null() {
            let resolved = Kotlin_RustObjC_resolveConverter(info);
            cache.store(resolved as *mut (), Release);
            resolved
        } else {
            // The slot stores a convertReferenceToRetainedObjC function.
            core::mem::transmute(cached)
        };
        let result = convert(object);
        // Converters return +1. A local result can borrow an association
        // above, but must autorelease a freshly created wrapper.
        if RETAIN {
            result
        } else {
            objc_autorelease(result)
        }
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_refToRetainedObjC(object: KRef) -> ObjC {
        to_objc::<true>(object)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_refToLocalObjC(object: KRef) -> ObjC {
        to_objc::<false>(object)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_refToObjC(object: KRef) -> ObjC {
        objc_autorelease(to_objc::<true>(object))
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_refFromObjC(
        object: ObjC,
        result: *mut KRef,
    ) -> KRef {
        assert_runnable();
        if object.is_null() {
            crate::memory::UpdateReturnRef(result, ptr::null_mut());
            return ptr::null_mut();
        }
        // objc_msgSend takes the exact method ABI, including Kotlin's
        // trailing return root. The release selector above has no arguments.
        let send: unsafe extern "C-unwind" fn(ObjC, ObjC, *mut KRef) -> KRef =
            core::mem::transmute(objc_msgSend as *const ());
        send(object, Kotlin_ObjCExport_toKotlinSelector, result)
    }

    // Unlike the ObjCExport API, these compiler intrinsics promise not to
    // unwind. Terminate with the active foreign exception at that boundary.
    #[no_mangle]
    unsafe extern "C" fn Kotlin_Interop_refToObjC(object: KRef) -> ObjC {
        noexcept(|| to_objc::<false>(object))
    }

    #[no_mangle]
    unsafe extern "C" fn Kotlin_Interop_refFromObjC(object: ObjC, result: *mut KRef) -> KRef {
        noexcept(|| Kotlin_ObjCExport_refFromObjC(object, result))
    }

    #[no_mangle]
    unsafe extern "C" fn Kotlin_ObjCExport_AllocInstanceWithAssociatedObject(
        info: *const TypeInfo,
        associated: ObjC,
        result: *mut KRef,
    ) -> KRef {
        let object = crate::memory::AllocInstance(info.cast(), result);
        crate::heap::objects::set_associated(object, associated);
        object
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_Interop_CreateObjCObjectHolder(
        object: ObjC,
        result: *mut KRef,
    ) -> KRef {
        if object.is_null() {
            Kotlin_RustObjC_assert(c"wrapped object must not be null".as_ptr());
        }
        Kotlin_ObjCExport_AllocInstanceWithAssociatedObject(
            theForeignObjCObjectTypeInfo,
            Kotlin_objc_retain_inNative(object),
            result,
        )
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_convertUnmappedObjCObject(
        object: ObjC,
        result: *mut KRef,
    ) -> KRef {
        let info = Kotlin_ObjCExport_getOrCreateTypeInfo(object_getClass(object));
        Kotlin_ObjCExport_AllocInstanceWithAssociatedObject(
            info,
            Kotlin_objc_retain_inNative(object),
            result,
        )
    }

    // Finalizer and uninstall have exclusive ownership. Keep the associated
    // object visible until the release callback finishes, as before.
    #[export_name = "Kotlin_Rust_releaseAssociated"]
    pub(crate) unsafe extern "C" fn release_associated(meta: KRef) {
        unsafe extern "C-unwind" fn release(object: *mut u8) {
            Kotlin_ObjCExport_releaseAssociatedObject(object.cast());
        }
        let object = slot(meta).load(SeqCst);
        if !object.is_null() {
            invoke_noexcept(release, object.cast());
            slot(meta).store(ptr::null_mut(), SeqCst);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::gc;
    use std::thread;

    #[test]
    fn nested_guards_restore_state_on_unwind() {
        let _lock = safepoint::tests::TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(safepoint::RUNNABLE);
        let result = std::panic::catch_unwind(|| unsafe {
            let _outer = Native::enter(&state, ptr::null_mut());
            assert_eq!(state.load(Relaxed), NATIVE);
            {
                let _nested = Native::enter(&state, ptr::null_mut());
                assert_eq!(state.load(Relaxed), NATIVE);
            }
            assert_eq!(state.load(Relaxed), NATIVE);
            panic!("simulated foreign unwind");
        });
        assert!(result.is_err());
        assert_eq!(state.load(Relaxed), safepoint::RUNNABLE);
    }

    #[test]
    fn direct_and_tagged_headers_have_no_association() {
        let mut info: KRef = ptr::null_mut();
        info = (&raw mut info).cast();
        for tag in 0..=gc::TAG_MASK {
            let mut object = info.map_addr(|addr| addr | tag);
            let address = (&raw mut object).cast();
            unsafe {
                assert!(Kotlin_ObjCExport_GetAssociatedObject(address).is_null());
                assert!(detach(address, || unreachable!()).is_null());
            }
        }
    }

    #[test]
    fn only_one_concurrent_detach_owns_the_release() {
        let mut meta = [0usize; 4];
        let reference = (&raw mut meta).cast();
        let header = AtomicPtr::new(reference);
        let object = &header;
        let address = || ptr::from_ref(object).cast_mut().cast();
        unsafe {
            slot(reference).store(reference.cast(), Release);
            assert_eq!(
                Kotlin_ObjCExport_GetAssociatedObject(address()),
                reference.cast()
            );
        }
        let winners = thread::scope(|s| {
            let threads = core::array::from_fn::<_, 8, _>(|_| {
                s.spawn(|| unsafe { !detach(address(), || true).is_null() })
            });
            threads
                .into_iter()
                .map(|t| t.join().unwrap() as usize)
                .sum::<usize>()
        });
        assert_eq!(winners, 1);
        unsafe {
            assert!(Kotlin_ObjCExport_GetAssociatedObject(address()).is_null());
            assert_eq!(
                sweep::flags(reference).load(Relaxed),
                sweep::RELEASE_ON_MAIN
            );
        }
    }
}
