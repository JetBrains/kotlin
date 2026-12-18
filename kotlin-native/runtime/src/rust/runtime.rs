/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Global and per-thread lifecycle, including the compiler's three initializer
//! passes. Calls into the platform runtime are kept outside the atomic fast paths.
use crate::{KRef, TypeInfo};
use core::ffi::c_void;
use core::ptr;
use core::sync::atomic::{AtomicPtr, AtomicUsize, Ordering::*};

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
}

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(p: *mut u8);
    fn abort() -> !;
    fn sched_yield() -> i32;
    fn SetKonanTerminateHandler();
    fn Kotlin_Rust_runtimeSlot() -> *mut *mut Runtime;
    fn Kotlin_Rust_onThreadExit(callback: unsafe extern "C" fn(*mut Runtime), arg: *mut Runtime);
    fn Kotlin_Rust_initPlatform();
    fn Kotlin_Rust_setRunnable(memory: Handle, runnable: bool, reentrant: bool);
    fn Kotlin_Rust_workerInit(memory: Handle) -> Handle;
    fn Kotlin_Rust_workerDeinit(worker: Handle) -> i32;
    fn Kotlin_Rust_workerCleanup(id: i32);
    fn Kotlin_Rust_threadId() -> usize;
    fn InitMemory() -> Handle;
    fn DeinitMemory(memory: Handle);
    fn CommitTLSStorage(memory: Handle);
    fn ClearTLS(memory: Handle);
    fn Kotlin_mm_switchThreadStateNative();
    fn Kotlin_mm_switchThreadStateRunnable();
}

extern "C-unwind" {
    fn Kotlin_Rust_invokeInitializer(init: Initializer, state: *mut usize, info: *const TypeInfo);
    fn StaticInitializationFailure(reason: KRef, info: *const TypeInfo) -> !;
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
    Kotlin_Rust_initPlatform();
    true
}

#[no_mangle]
unsafe extern "C" fn Kotlin_initRuntimeIfNeeded() {
    let slot = Kotlin_Rust_runtimeSlot();
    if (*slot).is_null() {
        init_runtime(slot);
    }
}

#[cold]
#[inline(never)]
unsafe extern "C" fn init_runtime(slot: *mut *mut Runtime) {
    SetKonanTerminateHandler();
    let runtime = calloc(1, core::mem::size_of::<Runtime>()).cast::<Runtime>();
    if runtime.is_null() {
        abort();
    }
    *slot = runtime;
    let first = Kotlin_Rust_initGlobalRuntime();
    let memory = InitMemory();
    (*runtime).memory = memory;
    Kotlin_Rust_setRunnable(memory, true, false);
    (*runtime).worker = Kotlin_Rust_workerInit(memory);

    // Keep in sync with IrToBitcode.kt.
    run_initializers(0, memory);
    CommitTLSStorage(memory);
    if first {
        run_initializers(1, memory);
    }
    run_initializers(2, memory);
    Kotlin_Rust_onThreadExit(thread_exit, runtime);
    Kotlin_Rust_setRunnable(memory, false, false);
}

unsafe fn deinit(runtime: *mut Runtime) {
    let memory = (*runtime).memory;
    ClearTLS(memory);
    Kotlin_Rust_setRunnable(memory, false, false);
    let id = Kotlin_Rust_workerDeinit((*runtime).worker);
    DeinitMemory(memory);
    Kotlin_Rust_workerCleanup(id);
    (*runtime).memory = ptr::null_mut();
    *Kotlin_Rust_runtimeSlot() = ptr::null_mut();
}

unsafe extern "C" fn thread_exit(runtime: *mut Runtime) {
    // Platform TLS can already have been reset. Use the callback argument
    // and tolerate an explicit deinit from the launcher before thread exit.
    if !(*runtime).memory.is_null() {
        *Kotlin_Rust_runtimeSlot() = runtime;
        Kotlin_Rust_setRunnable((*runtime).memory, true, true);
        deinit(runtime);
    }
    free(runtime.cast());
}

#[no_mangle]
unsafe extern "C" fn deinitRuntimeIfNeeded() {
    let runtime = *Kotlin_Rust_runtimeSlot();
    if !runtime.is_null() {
        deinit(runtime);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_shutdownRuntime() {
    let runtime = *Kotlin_Rust_runtimeSlot();
    if runtime.is_null() || STATUS.swap(SHUTDOWN, AcqRel) != RUNNING {
        abort();
    }
    Kotlin_Rust_setRunnable((*runtime).memory, false, false);
}

// File initialization state in generated code (RuntimePrivate.hpp). The high
// bits encode the owning thread to allow recursive access during initialization.
const UNINITIALIZED: usize = 0;
const INITIALIZING: usize = 1;
const INITIALIZED: usize = 2;
const FAILED: usize = 3;

#[inline(never)]
pub(crate) fn yield_thread() {
    unsafe { sched_yield() };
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
    let owner = (Kotlin_Rust_threadId() << 2) | INITIALIZING;
    if current == UNINITIALIZED {
        match atomic.compare_exchange(UNINITIALIZED, owner, AcqRel, Acquire) {
            Ok(_) => {
                Kotlin_Rust_invokeInitializer(init, state, info);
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
    Kotlin_Rust_invokeInitializer(init, local, info);
}
