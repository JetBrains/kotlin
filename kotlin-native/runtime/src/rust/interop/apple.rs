/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Objective-C references live at word two of ExtraObjectData on Apple.
//! ExtraObjectData.hpp and AllocatorImpl.cpp check this layout and flag bits.
//! Keep Objective-C pointers distinct from managed references. They are never
//! published as Kotlin roots and are owned until detach or finalization.

use crate::{gc, heap::sweep, KRef};
use core::ffi::c_void;
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::*};

type ObjC = *mut c_void;

#[inline]
unsafe fn metadata(object: KRef) -> Option<KRef> {
    // Pair with ExtraObjectData::Install. A direct TypeInfo points to itself,
    // a MetaObjHeader points to its object's TypeInfo instead.
    let header = AtomicPtr::from_ptr(object.cast::<KRef>())
        .load(Acquire)
        .map_addr(|addr| addr & !gc::TAG_MASK);
    (header.cast::<KRef>().read() != header).then_some(header)
}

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

#[cfg(not(test))]
pub(crate) use abi::release_associated;

#[cfg(not(test))]
mod abi {
    use super::*;

    type Action = unsafe extern "C-unwind" fn(ObjC) -> ObjC;

    extern "C" {
        static Kotlin_ObjCExport_releaseAsAssociatedObjectSelector: ObjC;
        fn pthread_main_np() -> i32;
        fn Kotlin_RustObjC_nullAssociation();
        fn Kotlin_RustObjC_dispose(object: ObjC, action: Action);
    }

    // Retain, release and pool operations can run arbitrary user code. The
    // Objective-C++ trampoline restores the original thread state on unwind,
    // without requiring a Rust exception personality in the linked program.
    extern "C-unwind" {
        fn Kotlin_RustObjC_inNative(reentrant: bool, arg: ObjC, action: Action) -> ObjC;
        fn objc_allocWithZone(class: ObjC) -> ObjC;
        fn objc_retain(object: ObjC) -> ObjC;
        fn objc_retainBlock(block: ObjC) -> ObjC;
        fn objc_retainAutoreleaseReturnValue(object: ObjC) -> ObjC;
        fn objc_release(object: ObjC);
        fn _Block_copy(block: ObjC) -> ObjC;
        // Exact signature of -releaseAsAssociatedObject (no additional args).
        fn objc_msgSend(object: ObjC, selector: ObjC);
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_allocWithZone(class: ObjC) -> ObjC {
        Kotlin_RustObjC_inNative(false, class, objc_allocWithZone)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retain_inNative(object: ObjC) -> ObjC {
        Kotlin_RustObjC_inNative(true, object, objc_retain)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retainBlock_inNative(block: ObjC) -> ObjC {
        Kotlin_RustObjC_inNative(true, block, objc_retainBlock)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_retainAutoreleaseReturnValue_inNative(
        object: ObjC,
    ) -> ObjC {
        Kotlin_RustObjC_inNative(true, object, objc_retainAutoreleaseReturnValue)
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_release_inNative(object: ObjC) {
        unsafe extern "C-unwind" fn release(object: ObjC) -> ObjC {
            objc_release(object);
            ptr::null_mut()
        }
        Kotlin_RustObjC_inNative(true, object, release);
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_Block_copy(block: ObjC) -> ObjC {
        _Block_copy(block)
    }

    unsafe extern "C-unwind" fn release_as_associated(object: ObjC) -> ObjC {
        objc_msgSend(object, Kotlin_ObjCExport_releaseAsAssociatedObjectSelector);
        ptr::null_mut()
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_ObjCExport_releaseAssociatedObject(object: ObjC) {
        if object.is_null() {
            Kotlin_RustObjC_nullAssociation();
            return;
        }
        Kotlin_RustObjC_inNative(true, object, release_as_associated);
    }

    #[no_mangle]
    unsafe extern "C-unwind" fn Kotlin_objc_detachObjCObject(object: KRef) {
        let old = detach(object, || pthread_main_np() == 1);
        if !old.is_null() {
            Kotlin_ObjCExport_releaseAssociatedObject(old);
        }
    }

    // Finalizer and uninstall have exclusive ownership. Keep the associated
    // object visible until the release callback finishes, as before.
    #[export_name = "Kotlin_Rust_releaseAssociated"]
    pub(crate) unsafe extern "C" fn release_associated(meta: KRef) {
        let object = slot(meta).load(SeqCst);
        if !object.is_null() {
            Kotlin_RustObjC_dispose(object, release_as_associated);
            slot(meta).store(ptr::null_mut(), SeqCst);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::thread;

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
