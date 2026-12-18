/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! A memory dump and a collection both need exclusive access to the heap
//! across their entire operation, including the concurrent part of a GC.

use crate::safepoint::{suspension, NATIVE, RUNNABLE};
use crate::sync::{Guard, StaticMutex};
use core::ffi::{c_int, CStr};
use core::sync::atomic::{AtomicI32, Ordering::SeqCst};

// GlobalData owns one collector for the lifetime of the process.
static LOCK: StaticMutex = StaticMutex::new();

pub(super) fn acquire() -> Guard<'static> {
    LOCK.lock()
}

// A dump starts on a runnable Kotlin thread. It must not block a collector
// waiting for this same thread to suspend. When contended, publish native
// state until we own both the lock and the next pause. We can then restore
// runnable directly: a regular reentry poll might wait for mutator assists
// from a future collection, which cannot start until this dump unlocks.
fn with_dump_lock(state: &AtomicI32, dump: impl FnOnce() -> bool) -> bool {
    const REASON: &CStr = c"Memory dump";
    let _guard = match LOCK.try_lock() {
        Some(guard) if suspension::try_request(REASON) => guard,
        held => {
            state.store(NATIVE, SeqCst);
            let guard = held.unwrap_or_else(acquire);
            suspension::request_from_native(REASON);
            state.store(RUNNABLE, SeqCst);
            guard
        }
    };
    let success = dump();
    unsafe { suspension::resume_threads() };
    success
}

// The state and registration belong to the calling mutator. The C++ file
// writer catches I/O failures and never unwinds across this callback.
#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_dump(
    thread: *mut u8,
    state: &AtomicI32,
    fd: c_int,
    omit_primitive_arrays: bool,
    dump: unsafe extern "C" fn(c_int, bool) -> bool,
) -> bool {
    with_dump_lock(state, || {
        super::roots::wait_for_threads(thread);
        dump(fd, omit_primitive_arrays)
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::safepoint;
    use std::thread;

    fn assert_dump(state: &AtomicI32) {
        assert_eq!(state.load(SeqCst), RUNNABLE);
        let reason = suspension::Kotlin_Rust_suspensionReason();
        assert!(!reason.is_null());
        assert_eq!(unsafe { CStr::from_ptr(reason.cast()) }, c"Memory dump");
        assert!(LOCK.try_lock().is_none());
    }

    #[test]
    fn failed_dump_releases_pause_and_lock() {
        let _test = safepoint::tests::TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(RUNNABLE);
        assert!(!with_dump_lock(&state, || {
            assert_dump(&state);
            false
        }));
        assert_eq!(state.load(SeqCst), RUNNABLE);
        assert!(suspension::Kotlin_Rust_suspensionReason().is_null());
        assert!(!safepoint::Kotlin_Rust_safePointsActive());
        assert!(LOCK.try_lock().is_some());
    }

    #[test]
    fn dump_waits_in_native_for_collector_or_an_unrelated_pause() {
        let _test = safepoint::tests::TEST_LOCK.lock().unwrap();
        for collector in [true, false] {
            let state = AtomicI32::new(RUNNABLE);
            let held = collector.then(acquire);
            safepoint::Kotlin_Rust_activateSafePoints();
            assert!(suspension::try_request(c"Other pause"));
            thread::scope(|scope| {
                let dump = scope.spawn(|| {
                    with_dump_lock(&state, || {
                        assert_dump(&state);
                        true
                    })
                });
                suspension::wait_for_mutator(&state);
                assert_eq!(state.load(SeqCst), NATIVE);
                assert!(!dump.is_finished());
                unsafe { suspension::resume_threads() };
                drop(held);
                assert!(dump.join().unwrap());
            });
            assert_eq!(state.load(SeqCst), RUNNABLE);
            assert!(suspension::Kotlin_Rust_suspensionReason().is_null());
            assert!(safepoint::Kotlin_Rust_safePointsActive());
            safepoint::Kotlin_Rust_deactivateSafePoints();
        }
    }
}
