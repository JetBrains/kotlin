/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! A pause has one owner. Mutators advertise native state before waiting.
//! Keep short pauses entirely in user space and use the shared platform
//! condition variable for long pauses or preempted collectors.

use super::{Kotlin_Rust_activateSafePoints, Kotlin_Rust_deactivateSafePoints, NATIVE, RUNNABLE};
use crate::sync::{park_for_suspension, wake_suspended};
use core::ffi::CStr;
use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicPtr, AtomicUsize, Ordering::*};

// A bounded number of hints, not a time guarantee. PAUSE can be considerably
// more expensive on x86 than the corresponding hint on arm64.
const SPINS: usize = if cfg!(target_arch = "aarch64") {
    2048
} else {
    128
};

// Mutators spin on the reason while the collector is writing other GC
// state. Give it a separate cache line, including on Apple Silicon, so a
// registry update or polling-count change cannot invalidate those reads.
#[repr(align(128))]
struct Suspension {
    reason: AtomicPtr<u8>,
    sleepers: AtomicUsize,
}

static SUSPENSION: Suspension = Suspension::new();

impl Suspension {
    const fn new() -> Self {
        Self {
            reason: AtomicPtr::new(ptr::null_mut()),
            sleepers: AtomicUsize::new(0),
        }
    }

    fn request(&self, reason: *mut u8) -> bool {
        self.reason
            .compare_exchange(ptr::null_mut(), reason, SeqCst, SeqCst)
            .is_ok()
    }

    fn resume(&self) -> bool {
        self.reason.store(ptr::null_mut(), SeqCst);
        // Paired with registration followed by a recheck in wait(). In the
        // SC order we see the sleeper or it sees the completed pause.
        self.sleepers.load(SeqCst) != 0
    }

    fn wait(&self, park: impl Fn()) {
        for _ in 0..SPINS {
            if self.reason.load(Acquire).is_null() {
                return;
            }
            core::hint::spin_loop();
        }
        self.sleepers.fetch_add(1, SeqCst);
        while !self.reason.load(SeqCst).is_null() {
            park();
        }
        self.sleepers.fetch_sub(1, SeqCst);
    }

    fn reenter(&self, state: &AtomicI32, park: impl Fn()) {
        loop {
            self.wait(&park);
            // A second requester can acquire the pause between the last
            // observation of null and the return to Kotlin. Either it sees
            // RUNNABLE and waits, or our recheck sees the new request. Do
            // not touch the stack roots until this handshake succeeds.
            state.store(RUNNABLE, SeqCst);
            if self.reason.load(SeqCst).is_null() {
                return;
            }
            state.store(NATIVE, SeqCst);
        }
    }
}

#[no_mangle]
pub(crate) extern "C" fn Kotlin_Rust_suspensionReason() -> *mut u8 {
    SUSPENSION.reason.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_Rust_trySuspendThreads(reason: *mut u8) -> bool {
    // Activate polling before publishing the request. A failed contender
    // releases only its own activation, including when a scheduler is active.
    Kotlin_Rust_activateSafePoints();
    if SUSPENSION.request(reason) {
        return true;
    }
    Kotlin_Rust_deactivateSafePoints();
    false
}

pub(crate) fn try_request(reason: &'static CStr) -> bool {
    Kotlin_Rust_trySuspendThreads(reason.as_ptr().cast_mut().cast())
}

// Only an unregistered or native thread may wait here. A runnable thread
// could itself be preventing the current suspension from completing.
pub(crate) fn request_from_native(reason: &'static CStr) {
    while !try_request(reason) {
        SUSPENSION.wait(park_for_suspension);
    }
}

#[export_name = "Kotlin_Rust_resumeThreads"]
pub(crate) unsafe extern "C" fn resume_threads() {
    let wake = SUSPENSION.resume();
    Kotlin_Rust_deactivateSafePoints();
    if wake {
        wake_suspended();
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_waitUntilResumed() {
    SUSPENSION.wait(park_for_suspension);
}

pub(crate) fn wait_for_mutator(state: &AtomicI32) {
    // Reentry checks this same request after publishing RUNNABLE. Once we
    // see NATIVE the thread cannot touch Kotlin roots before we resume it.
    // Avoid a scheduler handoff for a mutator already entering a safepoint.
    let mut spins = SPINS;
    while state.load(SeqCst) != NATIVE {
        if spins == 0 {
            crate::runtime::yield_thread();
        } else {
            core::hint::spin_loop();
            spins -= 1;
        }
    }
}

#[export_name = "Kotlin_Rust_resumeMutator"]
pub(crate) extern "C" fn resume_mutator(state: &AtomicI32) {
    SUSPENSION.reenter(state, park_for_suspension);
}

// Rust collectors have no OnSuspendForGC work. Once the thread publishes
// native state, its roots are stable until the full reentry handshake.
#[inline]
pub(crate) fn suspend_if_requested(state: &AtomicI32) {
    if !SUSPENSION.reason.load(SeqCst).is_null() {
        state.store(NATIVE, SeqCst);
        resume_mutator(state);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{sync::Barrier, thread};

    #[test]
    fn collector_waits_for_a_runtime_pause_and_preserves_scheduler_polls() {
        let _guard = crate::safepoint::tests::TEST_LOCK.lock().unwrap();
        let dump = c"memory dump".as_ptr().cast_mut().cast();
        let collection = c"collection";
        Kotlin_Rust_activateSafePoints();
        assert!(Kotlin_Rust_trySuspendThreads(dump));
        thread::scope(|scope| {
            let collector = scope.spawn(|| {
                request_from_native(collection);
                assert_eq!(
                    Kotlin_Rust_suspensionReason(),
                    collection.as_ptr().cast_mut().cast()
                );
                assert!(!Kotlin_Rust_trySuspendThreads(ptr::dangling_mut()));
                unsafe { resume_threads() };
            });
            while SUSPENSION.sleepers.load(SeqCst) == 0 && !collector.is_finished() {
                thread::yield_now();
            }
            assert_eq!(Kotlin_Rust_suspensionReason(), dump);
            unsafe { resume_threads() };
        });
        assert!(Kotlin_Rust_suspensionReason().is_null());
        assert!(crate::safepoint::Kotlin_Rust_safePointsActive());
        Kotlin_Rust_deactivateSafePoints();
        assert!(!crate::safepoint::Kotlin_Rust_safePointsActive());
    }

    #[test]
    fn adaptive_poll_publishes_native_until_the_pause_ends() {
        let _guard = crate::safepoint::tests::TEST_LOCK.lock().unwrap();
        let state = AtomicI32::new(RUNNABLE);
        suspend_if_requested(&state);
        assert_eq!(state.load(SeqCst), RUNNABLE);
        assert!(try_request(c"Collection"));
        thread::scope(|scope| {
            let mutator = scope.spawn(|| suspend_if_requested(&state));
            wait_for_mutator(&state);
            assert!(!mutator.is_finished());
            unsafe { resume_threads() };
            mutator.join().unwrap();
        });
        assert_eq!(state.load(SeqCst), RUNNABLE);
    }

    #[test]
    fn suspension_observes_writes_before_the_mutator_enters_native() {
        let state = AtomicI32::new(RUNNABLE);
        let root = AtomicUsize::new(0);
        thread::scope(|scope| {
            scope.spawn(|| {
                root.store(42, Relaxed);
                state.store(NATIVE, Release);
            });
            wait_for_mutator(&state);
            assert_eq!(root.load(Relaxed), 42);
        });
    }

    #[test]
    fn only_the_owner_can_win_and_a_short_pause_needs_no_wakeup() {
        let pause = Suspension::new();
        let reason = ptr::dangling_mut();
        assert!(pause.request(reason));
        assert!(!pause.request(reason));
        assert!(!pause.resume());
        let state = AtomicI32::new(NATIVE);
        pause.reenter(&state, || panic!("unexpected park"));
        assert_eq!(state.load(SeqCst), RUNNABLE);
    }

    #[test]
    fn a_sleeper_must_wait_through_back_to_back_pauses() {
        let pause = Suspension::new();
        let state = AtomicI32::new(NATIVE);
        let parked = Barrier::new(2);
        let wake = Barrier::new(2);
        assert!(pause.request(ptr::dangling_mut()));
        thread::scope(|scope| {
            scope.spawn(|| {
                pause.reenter(&state, || {
                    parked.wait();
                    wake.wait();
                });
            });
            for i in 0..2 {
                parked.wait();
                assert_eq!(state.load(SeqCst), NATIVE);
                assert!(pause.resume());
                if i == 0 {
                    assert!(pause.request(ptr::dangling_mut()));
                }
                wake.wait();
            }
        });
        assert_eq!(state.load(SeqCst), RUNNABLE);
        assert_eq!(pause.sleepers.load(SeqCst), 0);
    }
}
