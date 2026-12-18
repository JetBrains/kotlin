/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! A request stays on the submitting thread's stack. The registry either
//! rejects it or calls Accept exactly once while the destination is pinned.

use super::{futures, now_us, push, schedule, Execute, Inbox, Job};
use crate::{external::handles, gc::threads, runtime, KRef};
use core::ffi::c_void;

extern "C" {
    fn Kotlin_RustWorker_TrySubmit(id: i32, request: *const c_void) -> u32;
}

extern "C-unwind" {
    fn ThrowWorkerAlreadyTerminated() -> !;
}

enum Request {
    Regular { function: Execute, argument: KRef },
    After { operation: KRef, delay: u64 },
    Terminate { graceful: bool },
}

#[cold]
unsafe fn reject(request: Request) -> ! {
    // The registry has unlocked and the caller is runnable again. Only
    // rejected requests still own the producer's retained external handle.
    match request {
        Request::Regular { argument, .. } => handles::DisposeStablePointer(argument),
        Request::After { operation, .. } => handles::DisposeStablePointer(operation),
        Request::Terminate { .. } => {}
    }
    ThrowWorkerAlreadyTerminated()
}

#[inline]
unsafe fn submit(id: i32, request: Request) -> u32 {
    let result =
        runtime::with_native(|| Kotlin_RustWorker_TrySubmit(id, (&raw const request).cast()));
    if result == 0 {
        reject(request);
    }
    result
}

// Zero is reserved for a missing worker. Allocate a future only once the
// registry has accepted the request. Fire-and-forget jobs need no future.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustWorker_Accept(inbox: &Inbox, request: &Request) -> u32 {
    match *request {
        Request::Regular { function, argument } => {
            let future = futures::create();
            push(
                inbox,
                Job::Regular {
                    function,
                    argument,
                    future,
                },
                false,
            );
            future
        }
        Request::After { operation, delay } => {
            if delay == 0 {
                push(
                    inbox,
                    Job::After {
                        operation,
                        deadline: 0,
                    },
                    false,
                );
            } else {
                let deadline = now_us().wrapping_add(delay);
                schedule(
                    inbox,
                    Job::After {
                        operation,
                        deadline,
                    },
                );
            }
            1
        }
        Request::Terminate { graceful } => {
            let future = futures::create();
            push(inbox, Job::Terminate { future, graceful }, !graceful);
            future
        }
    }
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Worker_executeInternal(
    id: i32,
    argument: KRef,
    function: Execute,
) -> u32 {
    submit(id, Request::Regular { function, argument })
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Worker_executeAfterInternal(
    id: i32,
    operation: KRef,
    delay: i64,
) {
    threads::check(delay >= 0, c"afterMicroseconds cannot be negative");
    submit(
        id,
        Request::After {
            operation,
            delay: delay as u64,
        },
    );
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Worker_requestTerminationWorkerInternal(
    id: i32,
    graceful: bool,
) -> u32 {
    submit(id, Request::Terminate { graceful })
}
