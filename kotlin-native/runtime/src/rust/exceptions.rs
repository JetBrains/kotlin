/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Exception policy. Typed catches, the thrown object's RTTI and the C++
//! terminate slot stay with the native unwinder. No Rust panic runtime is used.
use crate::{platform, sync::StaticMutex, types, KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{AtomicPtr, AtomicUsize, Ordering::*};

type Handler = unsafe extern "C" fn();

struct Previous {
    handler: Handler,
    next: *mut Previous,
}

static LOCK: StaticMutex = StaticMutex::new();
static PREVIOUS: AtomicPtr<Previous> = AtomicPtr::new(ptr::null_mut());
static TERMINATING: AtomicUsize = AtomicUsize::new(0);

extern "C" {
    static Kotlin_runtimeAssertsMode: i32;
    static theThrowableTypeInfo: *const TypeInfo;
    fn Kotlin_Rust_invalidThrow();
    fn Kotlin_Rust_hasTerminate() -> bool;
    fn Kotlin_Rust_swapTerminate() -> Option<Handler>;
    fn Kotlin_Rust_flushException(exception: KRef) -> !;
    fn Kotlin_mm_switchThreadStateNative();
    fn ReportUnhandledException(exception: KRef);
    fn malloc(size: usize) -> *mut u8;
    fn free(block: *mut u8);
    fn abort() -> !;
    fn sleep(seconds: u32) -> u32;
    fn _Exit(status: i32) -> !;
}

extern "C-unwind" {
    fn Kotlin_Rust_throw(exception: KRef) -> !;
}

#[no_mangle]
unsafe extern "C-unwind" fn ThrowException(exception: KRef) -> ! {
    if Kotlin_runtimeAssertsMode != 0
        && (exception.is_null() || !types::IsInstanceInternal(exception, theThrowableTypeInfo))
    {
        Kotlin_Rust_invalidThrow();
    }
    Kotlin_Rust_throw(exception)
}

#[no_mangle]
pub(crate) unsafe extern "C" fn SetKonanTerminateHandler() {
    // Every attachment rechecks the process-wide slot because a foreign
    // library may have installed a handler since the last call. Avoid both
    // locking and growing the chain when Kotlin already owns it.
    if Kotlin_Rust_hasTerminate() {
        return;
    }
    let _guard = LOCK.lock();
    // set_terminate returns the actual predecessor even if a foreign
    // installation raced our check. Never enqueue the Kotlin handler itself.
    if let Some(handler) = Kotlin_Rust_swapTerminate() {
        let entry = malloc(core::mem::size_of::<Previous>()).cast::<Previous>();
        if entry.is_null() {
            abort();
        }
        entry.write(Previous {
            handler,
            next: PREVIOUS.load(Relaxed),
        });
        PREVIOUS.store(entry, Relaxed);
    }
}

unsafe fn pop_handler() -> Option<Handler> {
    let _guard = LOCK.lock();
    let entry = PREVIOUS.load(Relaxed);
    if entry.is_null() {
        return None;
    }
    let Previous { handler, next } = entry.read();
    PREVIOUS.store(next, Relaxed);
    free(entry.cast());
    Some(handler)
}

// One owner may recursively enter through foreign handlers. Other threads
// must not block a GC needed by the owner while it prints the exception.
unsafe fn terminate(action: impl FnOnce()) -> ! {
    platform::without_checks(|| {
        let id = platform::thread_id();
        if let Err(owner) = TERMINATING.compare_exchange(0, id, Relaxed, Relaxed) {
            if owner != id {
                let state = crate::runtime::attached_state(ptr::null_mut());
                if !state.is_null() && (*state).load(Relaxed) == crate::safepoint::RUNNABLE {
                    Kotlin_mm_switchThreadStateNative();
                }
                sleep(5);
                _Exit(1);
            }
        }
        action();
        abort();
    })
}

// Keep the indirect callback outside the checker guard's cleanup scope.
// A terminate handler may reenter Kotlin, but cannot unwind through here.
#[inline(never)]
unsafe extern "C" fn run_previous() {
    // Release LOCK before calling out. A saved handler may delegate
    // back to us, which must pop the next entry in LIFO order.
    if let Some(handler) = pop_handler() {
        handler();
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_runPreviousHandler() -> ! {
    terminate(|| run_previous())
}

#[no_mangle]
unsafe extern "C" fn Kotlin_terminateWithUnhandledException(exception: KRef) -> ! {
    terminate(|| {
        ReportUnhandledException(exception);
        Kotlin_Rust_flushException(exception)
    })
}
