/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Kotlin exception payloads and policy on the Itanium exception ABI.
//! The platform unwinder owns the allocation and the process terminate slot.
use crate::external::handles;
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
    fn malloc(size: usize) -> *mut u8;
    fn free(block: *mut u8);
    fn abort() -> !;
    fn sleep(seconds: u32) -> u32;
    fn _Exit(status: i32) -> !;
}

// The only executable catch clauses live in unwind.ll. A Kotlin catch
// owns one reference to the exception record. Foreign failures propagate.
pub(crate) type Callback = unsafe extern "C-unwind" fn(KRef);

extern "C" {
    #[link_name = "_ZTI18ExceptionObjHolder"]
    static HOLDER_RTTI: u8;
    fn __cxa_allocate_exception(bytes: usize) -> KRef;
    fn __cxa_end_catch();
    #[link_name = "_ZSt9terminatev"]
    fn terminate_current() -> !;
    fn Kotlin_Rust_invokeOrFail(
        callback: Callback,
        argument: KRef,
        fail: unsafe extern "C" fn() -> !,
    );
}

extern "C-unwind" {
    fn __cxa_throw(payload: KRef, rtti: *const u8, destroy: unsafe extern "C" fn(KRef)) -> !;
    fn Kotlin_Rust_catchKotlin(callback: Callback, argument: KRef) -> KRef;
    pub(crate) fn ReportUnhandledException(exception: KRef);
    fn Kotlin_runUnhandledExceptionHook(exception: KRef);
    fn Kotlin_Rust_rethrowCurrent(unused: KRef);
}

#[inline]
pub(crate) unsafe fn invoke_noexcept(callback: Callback, argument: KRef) {
    Kotlin_Rust_invokeOrFail(callback, argument, terminate_current);
}

// The LLVM catch boundary invokes the callback once and terminates on
// unwind. The callback consumes F and only a normal return initializes T.
// Keep the ABI fixed even when a foreign operation returns a pointer.
#[cfg(target_vendor = "apple")]
#[inline]
pub(crate) unsafe fn noexcept<T, F: FnOnce() -> T>(action: F) -> T {
    use core::mem::{ManuallyDrop, MaybeUninit};

    struct Call<F, T> {
        action: ManuallyDrop<F>,
        result: MaybeUninit<T>,
    }

    unsafe extern "C-unwind" fn invoke<T, F: FnOnce() -> T>(raw: KRef) {
        let call = &mut *raw.cast::<Call<F, T>>();
        let action = ManuallyDrop::take(&mut call.action);
        call.result.write(action());
    }

    let mut call = Call::<F, T> {
        action: ManuallyDrop::new(action),
        result: MaybeUninit::uninit(),
    };
    invoke_noexcept(invoke::<T, F>, (&raw mut call).cast());
    call.result.assume_init()
}

// Match the trivial one-word ExceptionObjHolder in Memory.h. The ABI
// owns the exception allocation, including any exception_ptr copies.
// No vtable, derived class or knowledge of the unwinder's private header.
#[repr(transparent)]
struct Holder(KRef);

unsafe extern "C" fn destroy(payload: KRef) {
    // The final owner can be a foreign thread or a late TLS destructor.
    handles::DisposeStablePointer((*payload.cast::<Holder>()).0);
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Rust_throwUnchecked(exception: KRef) -> ! {
    throw(exception)
}

#[inline(always)]
unsafe fn throw(exception: KRef) -> ! {
    let payload = __cxa_allocate_exception(size_of::<Holder>());
    payload
        .cast::<Holder>()
        .write(Holder(handles::CreateStablePointer(exception)));
    __cxa_throw(payload, &raw const HOLDER_RTTI, destroy)
}

#[inline]
unsafe fn target(payload: KRef) -> KRef {
    handles::Kotlin_Rust_refTarget((*payload.cast::<Holder>()).0)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_getExceptionObject(payload: KRef, slot: *mut KRef) -> KRef {
    let exception = target(payload);
    crate::memory::UpdateReturnRef(slot, exception);
    exception
}

// A catch must end in LIFO order on the thread that entered it. Keep
// this token on the stack, including while throwing a translated failure.
pub(crate) struct Caught(KRef);

impl Caught {
    pub(crate) unsafe fn object(&self) -> KRef {
        target(self.0)
    }
}

impl Drop for Caught {
    fn drop(&mut self) {
        unsafe { __cxa_end_catch() }
    }
}

#[inline]
pub(crate) unsafe fn catch_kotlin(callback: Callback, argument: KRef) -> Option<Caught> {
    let payload = Kotlin_Rust_catchKotlin(callback, argument);
    if payload.is_null() {
        None
    } else {
        Some(Caught(payload))
    }
}

#[no_mangle]
unsafe extern "C-unwind" fn HandleCurrentExceptionWhenLeavingKotlinCode() -> ! {
    // A foreign exception escapes untouched. Terminate with the Kotlin
    // catch still active so the process handler can rethrow it.
    let _caught = catch_kotlin(Kotlin_Rust_rethrowCurrent, ptr::null_mut());
    terminate_current()
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Rust_processCurrent() {
    if let Some(failure) = catch_kotlin(Kotlin_Rust_rethrowCurrent, ptr::null_mut()) {
        // An exception_ptr can be rethrown on an unattached thread. A
        // terminating thread may also still be runnable, with no unwind.
        crate::runtime::enter_for_termination();
        let exception = failure.object();
        Kotlin_processUnhandledException(exception);
        Kotlin_terminateWithUnhandledException(exception);
    }
}

unsafe extern "C-unwind" fn process(exception: KRef) {
    if let Some(failure) = catch_kotlin(Kotlin_runUnhandledExceptionHook, exception) {
        Kotlin_terminateWithUnhandledException(failure.object());
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_processUnhandledException(exception: KRef) {
    // A foreign exception from the hook must enter native termination.
    invoke_noexcept(process, exception);
}

#[no_mangle]
unsafe extern "C-unwind" fn ThrowException(exception: KRef) -> ! {
    if Kotlin_runtimeAssertsMode != 0
        && (exception.is_null() || !types::IsInstanceInternal(exception, theThrowableTypeInfo))
    {
        Kotlin_Rust_invalidThrow();
    }
    throw(exception)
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
        // Printing the stack trace can itself throw. Never unwind through
        // the terminating frame or dispatch this secondary failure to a
        // foreign handler as though it were the original exception.
        Kotlin_Rust_invokeOrFail(ReportUnhandledException, exception, abort);
        Kotlin_Rust_flushException(exception)
    })
}
