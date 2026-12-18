/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The event loop is native between jobs. Kotlin callers of processQueue
//! and park enter the same dispatcher, including nested calls by the owner.
//! No inbox guard or reference to queue storage survives a call into Kotlin.

use super::{defer_termination, futures, next, peek, Execute, Inbox, Job};
use crate::{exceptions, external::handles, runtime, KRef};
use core::ptr;

extern "C" {
    fn Kotlin_RustWorker_Unregister(id: i32);
}

extern "C-unwind" {
    fn WorkerExecuteLaunchpad(function: Execute, argument: KRef) -> KRef;
    fn WorkerExecuteAfterLaunchpad(operation: KRef);
}

// Called from Kotlin's WorkerExecuteLaunchpad. Restore the caller's
// shadow stack even when the generated job unwinds through this function.
#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Worker_invokeCFunction(
    function: Execute,
    argument: KRef,
    slot: *mut KRef,
) -> KRef {
    runtime::with_saved_frame(|| function(argument, slot))
}

struct Invocation<'a> {
    job: &'a Job,
    result: KRef,
}

unsafe extern "C-unwind" fn launch(raw: KRef) {
    // Drop the pool after returning to native, inside the catch boundary.
    // Its destructors can call back into Kotlin or spin a nested event loop.
    #[cfg(target_vendor = "apple")]
    let _pool = crate::interop::apple::WorkerPool::push();
    let call = &mut *raw.cast::<Invocation>();
    runtime::with_runnable(|| {
        // Both Kotlin launchpads adopt and release their argument handle.
        // A successful regular job returns a retained handle, possibly null.
        match *call.job {
            Job::Regular {
                function, argument, ..
            } => {
                call.result = WorkerExecuteLaunchpad(function, argument);
            }
            Job::After { operation, .. } => WorkerExecuteAfterLaunchpad(operation),
            Job::Terminate { .. } => super::abort(),
        }
    });
}

#[cold]
unsafe fn report(inbox: &Inbox, job: &Job, failure: exceptions::Caught) {
    // The catch owns the throwable across safepoints and while the handler
    // runs. Only Kotlin failures reach this path. Foreign failures propagate.
    runtime::with_runnable(move || {
        if inbox.report {
            if matches!(job, Job::Regular { .. }) {
                exceptions::ReportUnhandledException(failure.object());
            } else {
                exceptions::Kotlin_processUnhandledException(failure.object());
            }
        }
        drop(failure);
    });
}

// Enter and return in native state. A stop request never counts as a
// processed job for the public park and processQueue APIs.
unsafe fn dispatch(inbox: &Inbox, job: Job) -> bool {
    if let Job::Terminate { future, graceful } = job {
        if graceful && defer_termination(inbox, job) {
            return false;
        }
        inbox.terminated.set(true);
        Kotlin_RustWorker_Unregister(inbox.id);
        futures::complete(future, ptr::null_mut(), true);
        return false;
    }

    let mut call = Invocation {
        job: &job,
        result: ptr::null_mut(),
    };
    let failure = exceptions::catch_kotlin(launch, (&raw mut call).cast());
    let ok = failure.is_none();
    if let Some(failure) = failure {
        report(inbox, &job, failure);
    }
    if let Job::Regular { future, .. } = job {
        futures::complete(future, call.result, ok);
    }
    true
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_RustWorker_RunLoop(inbox: &Inbox) {
    // Nested dispatch can terminate the worker while the outer job runs.
    // Publish that job's result before leaving the loop.
    while !inbox.terminated.get() {
        if let Some(job) = next(inbox, -1, false) {
            dispatch(inbox, job);
        }
    }
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_RustWorker_Poll(inbox: &Inbox) -> bool {
    !inbox.terminated.get()
        && runtime::with_native(|| next(inbox, 0, true).is_some_and(|job| dispatch(inbox, job)))
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_RustWorker_Park(
    inbox: &Inbox,
    timeout: i64,
    process: bool,
) -> bool {
    !inbox.terminated.get()
        && runtime::with_native(|| {
            if process {
                next(inbox, timeout, false).is_some_and(|job| dispatch(inbox, job))
            } else {
                peek(inbox, timeout)
            }
        })
}

// A queued job has not entered its Kotlin launchpad. Dispose both heap
// and tagged permanent handles with the TLS-independent stable pointer ABI.
pub(super) unsafe fn cancel(job: Job) {
    match job {
        Job::Regular {
            argument, future, ..
        } => {
            handles::DisposeStablePointer(argument);
            futures::cancel(future);
        }
        Job::After { operation, .. } => handles::DisposeStablePointer(operation),
        Job::Terminate { future, .. } => futures::cancel(future),
    }
}
