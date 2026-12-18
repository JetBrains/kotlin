/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Global and per-thread lifecycle, including the compiler's three initializer
//! passes. Calls into the platform runtime are kept outside the atomic fast paths.
#[cfg(not(test))]
use crate::exceptions::SetKonanTerminateHandler;
use crate::safepoint::{self, NATIVE, RUNNABLE};
use crate::{platform, tls, KRef, TypeInfo};
use core::ffi::c_void;
use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicPtr, AtomicUsize, Ordering::*};

type Handle = *mut c_void;
type Initializer = unsafe extern "C-unwind" fn();

#[repr(C)]
struct InitNode {
    init: unsafe extern "C" fn(i32, Handle),
    next: *mut InitNode,
}

#[repr(C)]
struct Runtime {
    memory: Handle,
    worker: Handle,
    thread: Handle,
    state: *const AtomicI32,
    tls: *mut tls::Storage,
    refs: *mut crate::external::Chain,
}

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(p: *mut u8);
    fn abort() -> !;
    fn sched_yield() -> i32;
    #[cfg(test)]
    fn SetKonanTerminateHandler();
    fn Kotlin_Rust_initSharedRuntime();
    #[cfg(target_vendor = "apple")]
    fn Kotlin_ObjCExport_initialize();
    fn Kotlin_Rust_workerInit(memory: Handle) -> Handle;
    fn Kotlin_Rust_workerDeinit(worker: Handle) -> i32;
    fn Kotlin_Rust_workerCleanup(id: i32);
    fn InitMemory() -> Handle;
    fn DeinitMemory(memory: Handle);
    fn Kotlin_mm_switchThreadStateNative();
    fn Kotlin_mm_switchThreadStateRunnable();
}

extern "C-unwind" {
    #[cfg(test)]
    fn invoke_initializer(init: Initializer, state: *mut usize, info: *const TypeInfo);
    fn StaticInitializationFailure(reason: KRef, info: *const TypeInfo) -> !;
}

// Generated Kotlin calls can leave frames behind on a foreign unwind.
// Restore the shadow stack before changing state or reaching a safepoint.
#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn with_saved_frame<R>(action: impl FnOnce() -> R) -> R {
    use crate::memory::Frame;
    extern "C" {
        fn getCurrentFrame() -> *mut Frame;
        fn SetCurrentFrame(frame: *mut Frame);
    }

    struct RestoreFrame(*mut Frame);
    impl Drop for RestoreFrame {
        fn drop(&mut self) {
            unsafe { SetCurrentFrame(self.0) }
        }
    }

    let _frame = RestoreFrame(getCurrentFrame());
    action()
}

#[cfg(not(test))]
unsafe extern "C-unwind" fn run_initializer(argument: KRef) {
    let init = *argument.cast::<Initializer>();
    with_saved_frame(|| init());
}

#[cfg(not(test))]
unsafe fn invoke_initializer(init: Initializer, state: *mut usize, info: *const TypeInfo) {
    if let Some(failure) =
        crate::exceptions::catch_kotlin(run_initializer, ptr::from_ref(&init).cast_mut().cast())
    {
        // Keep the original root alive until the wrapper has been thrown.
        // Another thread observing FAILED must never retry the initializer.
        AtomicUsize::from_ptr(state).store(FAILED, Release);
        StaticInitializationFailure(failure.object(), info);
    }
}

static HEAD: AtomicPtr<InitNode> = AtomicPtr::new(ptr::null_mut());
static TAIL: AtomicPtr<InitNode> = AtomicPtr::new(ptr::null_mut());

// Registration is serialized by the loader before any thread runs the list.
#[no_mangle]
unsafe extern "C" fn AppendToInitializersTail(node: *mut InitNode) {
    let tail = TAIL.swap(node, Relaxed);
    if tail.is_null() {
        HEAD.store(node, Relaxed);
    } else {
        (*tail).next = node;
    }
}

unsafe fn run_initializers(phase: i32, memory: Handle) {
    let mut node = HEAD.load(Relaxed);
    while !node.is_null() {
        ((*node).init)(phase, memory);
        node = (*node).next;
    }
}

const NEW: usize = 0;
const RUNNING: usize = 1;
const SHUTDOWN: usize = 2;
static STATUS: AtomicUsize = AtomicUsize::new(NEW);

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_initGlobalRuntime() -> bool {
    // InitMemory waits for the winning thread to publish GlobalData.
    if STATUS
        .compare_exchange(NEW, RUNNING, AcqRel, Acquire)
        .is_err()
    {
        return false;
    }
    crate::logging::init();
    Kotlin_Rust_initSharedRuntime();
    #[cfg(target_vendor = "apple")]
    Kotlin_ObjCExport_initialize();
    true
}

// During teardown the POSIX key has already been cleared. Reinstall a
// tagged value for reentry while making the checker and DeinitMemory avoid
// compiler TLS, which may have been destroyed before this callback ran.
static CURRENT: platform::ThreadSlot = platform::ThreadSlot::new();
const EXITING: usize = 1;
// The regular finalizer worker must never wait for its own queue. Tag
// before running Kotlin initializers, which can themselves call GC.collect.
const FINALIZER: usize = 2;
const _: () = assert!(core::mem::align_of::<Runtime>() >= 4);

#[inline]
fn runtime_from(raw: *mut u8) -> *mut Runtime {
    raw.map_addr(|a| a & !(EXITING | FINALIZER)).cast()
}

pub(crate) fn is_finalizer_thread() -> bool {
    CURRENT.get().addr() & FINALIZER != 0
}

#[inline]
fn current() -> *mut Runtime {
    runtime_from(CURRENT.get())
}

#[no_mangle]
extern "C" fn Kotlin_Rust_isThreadExiting() -> bool {
    if !CURRENT.installed() {
        return false;
    }
    let raw = CURRENT.get();
    raw.is_null() || raw.addr() & EXITING != 0
}

// Called once before publishing the registry entry. Standalone registry
// clients do not own a Runtime. The addresses stay pinned through DeinitMemory.
#[cfg(not(test))]
pub(crate) unsafe fn on_attach(
    thread: *mut u8,
    state: *const AtomicI32,
    tls: *mut tls::Storage,
    refs: *mut crate::external::Chain,
) {
    let runtime = current();
    if !runtime.is_null() && (*runtime).memory.is_null() {
        (*runtime).thread = thread.cast();
        (*runtime).state = state;
        (*runtime).tls = tls;
        (*runtime).refs = refs;
    }
}

#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn attached_state(thread: *mut c_void) -> *const AtomicI32 {
    let runtime = current();
    if runtime.is_null() || (!thread.is_null() && (*runtime).thread != thread) {
        ptr::null()
    } else {
        (*runtime).state
    }
}

#[cfg(all(target_vendor = "apple", not(test)))]
#[inline]
pub(crate) unsafe fn attached_thread_state() -> Option<(*const AtomicI32, *mut c_void)> {
    let runtime = current();
    if runtime.is_null() {
        None
    } else {
        Some(((*runtime).state, (*runtime).thread))
    }
}

#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn attached_refs() -> *mut crate::external::Chain {
    let runtime = current();
    if runtime.is_null() {
        ptr::null_mut()
    } else {
        (*runtime).refs
    }
}

#[inline]
unsafe fn switch(runtime: *mut Runtime, state: i32) -> i32 {
    safepoint::Kotlin_Rust_setThreadState((*runtime).state, state, (*runtime).thread)
}

// Keep state changes balanced even if a foreign exception leaves a
// worker callback. The return to runnable can block for GC, so release
// all locks inside the callback before returning.
#[cfg(not(test))]
#[inline]
unsafe fn with_state<R>(state: i32, action: impl FnOnce() -> R) -> R {
    struct Restore(*mut Runtime, i32);
    impl Drop for Restore {
        fn drop(&mut self) {
            unsafe {
                switch(self.0, self.1);
            }
        }
    }

    let runtime = current();
    let _guard = Restore(runtime, switch(runtime, state));
    action()
}

#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn with_native<R>(action: impl FnOnce() -> R) -> R {
    with_state(NATIVE, action)
}

#[cfg(not(test))]
#[inline]
pub(crate) unsafe fn with_runnable<R>(action: impl FnOnce() -> R) -> R {
    with_state(RUNNABLE, action)
}

// A nested run loop can deliver a callback while Kotlin is runnable. Enter
// native state before locking, arming timers or pushing a pool. An unattached
// main thread only needs a runtime when it actually drains Kotlin objects.
#[cfg(all(target_vendor = "apple", not(test)))]
pub(crate) unsafe fn run_loop_callback(action: impl FnOnce()) {
    let runtime = current();
    let runnable = !runtime.is_null()
        && !(*runtime).state.is_null()
        && (*(*runtime).state).load(Relaxed) == RUNNABLE;
    if runnable {
        switch(runtime, NATIVE);
    }
    action();
    if runnable {
        switch(runtime, RUNNABLE);
    }
}

// Both the regular worker and run loop callbacks enter in native state.
// Autorelease pool teardown can call back into Kotlin or spin a nested loop.
#[cfg(not(test))]
pub(crate) unsafe fn run_finalizers(action: impl FnOnce()) {
    let runtime = current();
    if runtime.is_null() {
        abort();
    }
    platform::with_pool(|| {
        switch(runtime, RUNNABLE);
        action();
        switch(runtime, NATIVE);
    });
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_initRuntimeIfNeeded() {
    if CURRENT.get().is_null() {
        init_runtime(0);
    }
}

// The terminate handler never returns. Entering runnable state is
// reentrant and requires no restoration on this path.
#[cfg(not(test))]
pub(crate) unsafe fn enter_for_termination() {
    Kotlin_initRuntimeIfNeeded();
    switch(current(), RUNNABLE);
}

#[cfg(not(test))]
pub(crate) unsafe fn init_finalizer_thread() {
    let raw = CURRENT.get();
    if raw.is_null() {
        init_runtime(FINALIZER);
    } else {
        CURRENT.set(raw.map_addr(|a| a | FINALIZER), thread_exit);
    }
}

#[cold]
#[inline(never)]
unsafe extern "C" fn init_runtime(tag: usize) {
    SetKonanTerminateHandler();
    let runtime = calloc(1, core::mem::size_of::<Runtime>()).cast::<Runtime>();
    if runtime.is_null() {
        abort();
    }
    CURRENT.set(runtime.cast::<u8>().map_addr(|a| a | tag), thread_exit);
    let first = Kotlin_Rust_initGlobalRuntime();
    let memory = InitMemory();
    (*runtime).memory = memory;
    if (*runtime).state.is_null() || switch(runtime, RUNNABLE) != NATIVE {
        abort();
    }
    (*runtime).worker = Kotlin_Rust_workerInit(memory);

    // Keep in sync with IrToBitcode.kt.
    run_initializers(0, memory);
    if !tls::commit(&mut *(*runtime).tls) {
        abort();
    }
    if first {
        run_initializers(1, memory);
    }
    run_initializers(2, memory);
    if switch(runtime, NATIVE) != RUNNABLE {
        abort();
    }
}

unsafe fn deinit(runtime: *mut Runtime) {
    if !tls::clear(&mut *(*runtime).tls) || switch(runtime, NATIVE) != RUNNABLE {
        abort();
    }
    let id = Kotlin_Rust_workerDeinit((*runtime).worker);
    DeinitMemory((*runtime).memory);
    (*runtime).state = ptr::null();
    (*runtime).refs = ptr::null_mut();
    Kotlin_Rust_workerCleanup(id);
    // Explicit shutdown also removes the key, cancelling its destructor.
    CURRENT.set(ptr::null_mut(), thread_exit);
    free(runtime.cast());
}

unsafe extern "C" fn thread_exit(raw: *mut u8) {
    CURRENT.set(raw.map_addr(|a| a | EXITING), thread_exit);
    let runtime = runtime_from(raw);
    switch(runtime, RUNNABLE);
    deinit(runtime);
}

#[no_mangle]
unsafe extern "C" fn deinitRuntimeIfNeeded() {
    let runtime = current();
    if !runtime.is_null() {
        deinit(runtime);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_shutdownRuntime() {
    let runtime = current();
    if runtime.is_null()
        || STATUS.swap(SHUTDOWN, AcqRel) != RUNNING
        || switch(runtime, NATIVE) != RUNNABLE
    {
        abort();
    }
}

// File initialization state in generated code (RuntimePrivate.hpp). The high
// bits encode the owning thread to allow recursive access during initialization.
const UNINITIALIZED: usize = 0;
const INITIALIZING: usize = 1;
const INITIALIZED: usize = 2;
const FAILED: usize = 3;

#[inline(never)]
pub(crate) extern "C" fn yield_thread() {
    // A contending scheduler may yield while runnable. Its ticket owner
    // never waits for a collection while holding the reservation.
    platform::without_checks(|| unsafe { sched_yield() });
}

#[cold]
unsafe fn wait_for_init(state: &AtomicUsize) -> usize {
    // Never block a collector waiting for us while the owner is suspended.
    Kotlin_mm_switchThreadStateNative();
    let mut spins = 64;
    let outcome = loop {
        let current = state.load(Acquire);
        if current == INITIALIZED || current == FAILED {
            break current;
        }
        if spins > 0 {
            spins -= 1;
            core::hint::spin_loop();
        } else {
            yield_thread();
        }
    };
    Kotlin_mm_switchThreadStateRunnable();
    outcome
}

#[no_mangle]
#[inline(never)]
unsafe extern "C-unwind" fn CallInitGlobalPossiblyLock(
    state: *mut usize,
    init: Initializer,
    info: *const TypeInfo,
) {
    let atomic = AtomicUsize::from_ptr(state);
    let mut current = atomic.load(Acquire);
    if current == INITIALIZED {
        return;
    }
    let owner = (platform::thread_id() << 2) | INITIALIZING;
    if current == UNINITIALIZED {
        match atomic.compare_exchange(UNINITIALIZED, owner, AcqRel, Acquire) {
            Ok(_) => {
                invoke_initializer(init, state, info);
                atomic.store(INITIALIZED, Release);
                return;
            }
            Err(observed) => current = observed,
        }
    }
    if current == owner {
        return;
    }
    if current & 3 == INITIALIZING {
        current = wait_for_init(atomic);
    }
    if current == FAILED {
        StaticInitializationFailure(ptr::null_mut(), info);
    }
}

#[no_mangle]
unsafe extern "C-unwind" fn CallInitThreadLocal(
    global: *mut usize,
    local: *mut usize,
    init: Initializer,
    info: *const TypeInfo,
) {
    if *local == FAILED
        || (!global.is_null() && AtomicUsize::from_ptr(global).load(Acquire) == FAILED)
    {
        StaticInitializationFailure(ptr::null_mut(), info);
    }
    *local = INITIALIZED;
    invoke_initializer(init, local, info);
}
