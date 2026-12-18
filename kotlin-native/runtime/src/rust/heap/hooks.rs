/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! A finalizable object may outlive its Kotlin referents. Only read the
//! external handle stored immediately after the header, never the referent
//! or any other managed field. The compiler supplies the two type identities.

use crate::{KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::*};

#[cfg(not(test))]
use crate::external::handles::Kotlin_native_internal_ref_disposeExternalRCRef as dispose;
#[cfg(not(test))]
extern "C" {
    static theCleanerImplTypeInfo: *const TypeInfo;
    static theRegularWeakReferenceImplTypeInfo: *const TypeInfo;
}

#[cfg(not(test))]
#[inline]
unsafe fn execute_cleaner(action: KRef) {
    extern "C-unwind" {
        fn Kotlin_internal_executeAndRelease(action: KRef);
    }
    crate::exceptions::invoke_noexcept(Kotlin_internal_executeAndRelease, action);
}

// CleanerImpl and RegularWeakReferenceImpl have this common prefix, checked
// in Cleaner.cpp and mm/Weak.cpp. Other finalizable types need not have it.
#[inline]
unsafe fn handle(object: KRef) -> KRef {
    object.cast::<KRef>().add(1).read()
}

type TestHook = unsafe extern "C" fn(KRef);
static TEST_HOOK: AtomicPtr<()> = AtomicPtr::new(ptr::null_mut());

#[no_mangle]
extern "C" fn Kotlin_Rust_setFinalizerHook(hook: Option<TestHook>) {
    TEST_HOOK.store(hook.map_or(ptr::null_mut(), |f| f as *mut ()), Release);
}

#[export_name = "DisposeRegularWeakReferenceImpl"]
unsafe extern "C" fn dispose_weak(object: KRef) {
    dispose(handle(object));
}

#[cfg(not(test))]
#[inline(never)]
#[export_name = "Kotlin_Rust_finalizeObject"]
pub(super) unsafe extern "C" fn run(object: KRef, info: *const TypeInfo) {
    dispatch(
        object,
        info,
        theCleanerImplTypeInfo,
        theRegularWeakReferenceImplTypeInfo,
    );
}

#[inline]
unsafe fn dispatch(
    object: KRef,
    info: *const TypeInfo,
    cleaner: *const TypeInfo,
    weak: *const TypeInfo,
) {
    let hook = TEST_HOOK.load(Acquire);
    if !hook.is_null() {
        // Only Kotlin_Rust_setFinalizerHook publishes a non-null function.
        core::mem::transmute::<*mut (), TestHook>(hook)(object);
    }
    if info == cleaner {
        execute_cleaner(handle(object));
    } else if info == weak {
        dispose_weak(object);
    }
}

#[cfg(test)]
use tests::{dispose, execute_cleaner};

#[cfg(test)]
mod tests {
    use super::*;

    static HOOK_OBJECT: AtomicPtr<u8> = AtomicPtr::new(ptr::null_mut());
    static ACTION: AtomicPtr<u8> = AtomicPtr::new(ptr::null_mut());
    static DISPOSED: AtomicPtr<u8> = AtomicPtr::new(ptr::null_mut());

    unsafe extern "C" fn hook(object: KRef) {
        HOOK_OBJECT.store(object, Relaxed);
    }

    pub(super) unsafe fn execute_cleaner(action: KRef) {
        ACTION.store(action, Relaxed);
    }

    pub(super) unsafe fn dispose(handle: KRef) {
        DISPOSED.store(handle, Relaxed);
    }

    #[test]
    fn override_observes_all_finalizers_without_replacing_the_type_specific_action() {
        let cleaner = ptr::without_provenance::<TypeInfo>(8);
        let weak = ptr::without_provenance::<TypeInfo>(16);
        let raw: KRef = ptr::without_provenance_mut(24);
        let mut words = [ptr::null_mut(), raw, ptr::without_provenance_mut(32)];
        let object = words.as_mut_ptr().cast();
        Kotlin_Rust_setFinalizerHook(Some(hook));
        unsafe { dispatch(object, cleaner, cleaner, weak) };
        assert_eq!(HOOK_OBJECT.swap(ptr::null_mut(), Relaxed), object);
        assert_eq!(ACTION.swap(ptr::null_mut(), Relaxed), raw);
        assert!(DISPOSED.load(Relaxed).is_null());
        unsafe { dispatch(object, weak, cleaner, weak) };
        assert_eq!(HOOK_OBJECT.swap(ptr::null_mut(), Relaxed), object);
        assert_eq!(DISPOSED.swap(ptr::null_mut(), Relaxed), raw);
        assert!(ACTION.load(Relaxed).is_null());
        let other = ptr::without_provenance::<TypeInfo>(40);
        unsafe { dispatch(object, other, cleaner, weak) };
        assert_eq!(HOOK_OBJECT.swap(ptr::null_mut(), Relaxed), object);
        Kotlin_Rust_setFinalizerHook(None);
        unsafe { dispatch(object, other, cleaner, weak) };
        assert!(HOOK_OBJECT.load(Relaxed).is_null());
        assert!(ACTION.load(Relaxed).is_null());
        assert!(DISPOSED.load(Relaxed).is_null());
    }
}
