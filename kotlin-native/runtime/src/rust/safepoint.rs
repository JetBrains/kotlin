/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Polling is a single load on the fast path. All activators share a count,
//! so enabling and disabling a poll requires no locks and no separate action
//! publication. Thread suspension and the scheduler can overlap activations.
pub(crate) mod suspension;

use core::ffi::c_void;
use core::sync::atomic::{AtomicI32, AtomicUsize, Ordering::*};

// Checked against ThreadState and its lock-free atomic storage in ThreadSuspension.cpp.
pub(crate) const RUNNABLE: i32 = 0;
pub(crate) const NATIVE: i32 = 1;
const _: () = assert!(size_of::<AtomicI32>() == 4 && align_of::<AtomicI32>() == 4);

static ACTIVE: AtomicUsize = AtomicUsize::new(0);

extern "C" {
    fn Kotlin_Rust_runSafePoint(thread: *mut c_void);
}

#[no_mangle]
pub(crate) extern "C" fn Kotlin_Rust_activateSafePoints() {
    ACTIVE.fetch_add(1, SeqCst);
}

#[no_mangle]
pub(crate) extern "C" fn Kotlin_Rust_deactivateSafePoints() {
    ACTIVE.fetch_sub(1, SeqCst);
}

#[no_mangle]
pub(crate) extern "C" fn Kotlin_Rust_safePointsActive() -> bool {
    ACTIVE.load(SeqCst) != 0
}

#[cold]
#[inline(never)]
unsafe extern "C" fn slow_path(thread: *mut c_void, sequential: bool) {
    // A native transition has already synchronized with the activating thread.
    // Only a relaxed loop poll needs the second load.
    if sequential || Kotlin_Rust_safePointsActive() {
        Kotlin_Rust_runSafePoint(thread);
    }
}

#[no_mangle]
pub(crate) unsafe extern "C" fn Kotlin_Rust_poll(thread: *mut c_void, sequential: bool) {
    // Native -> runnable must observe any outstanding suspension request
    // in the same total order as the thread state exchange. Ordinary loop
    // polls can defer synchronization until they take the slow path.
    if ACTIVE.load(if sequential { SeqCst } else { Relaxed }) != 0 {
        slow_path(thread, sequential);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_setThreadState(
    state: *const AtomicI32,
    new_state: i32,
    thread: *mut c_void,
) -> i32 {
    // The collector publishes ACTIVE before checking each state. In the
    // sequentially consistent order, either it sees RUNNABLE and waits, or
    // this poll sees its activation (or a subsequent release of the mutator).
    let old_state = (*state).swap(new_state, SeqCst);
    if old_state == NATIVE && new_state == RUNNABLE {
        Kotlin_Rust_poll(thread, true);
    }
    old_state
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;
    use std::sync::{Barrier, Mutex};
    use std::thread;

    // The runtime has one process-wide activation count.
    pub(crate) static TEST_LOCK: Mutex<()> = Mutex::new(());

    struct Mutator {
        state: AtomicI32,
        observed: AtomicI32,
    }

    impl Mutator {
        fn new() -> Self {
            Self {
                state: AtomicI32::new(NATIVE),
                observed: AtomicI32::new(-1),
            }
        }

        fn switch(&self, new_state: i32) -> i32 {
            unsafe {
                Kotlin_Rust_setThreadState(
                    &self.state,
                    new_state,
                    core::ptr::from_ref(self).cast_mut().cast(),
                )
            }
        }
    }

    #[no_mangle]
    unsafe extern "C" fn Kotlin_Rust_runSafePoint(thread: *mut c_void) {
        let mutator = &*thread.cast::<Mutator>();
        mutator.observed.store(mutator.state.load(Relaxed), Relaxed);
    }

    #[test]
    fn only_leaving_native_polls_and_it_publishes_runnable_first() {
        let _guard = TEST_LOCK.lock().unwrap();
        let mutator = Mutator::new();
        Kotlin_Rust_activateSafePoints();
        Kotlin_Rust_activateSafePoints();
        Kotlin_Rust_deactivateSafePoints();
        assert_eq!(mutator.switch(NATIVE), NATIVE);
        assert_eq!(mutator.observed.load(Relaxed), -1);
        assert_eq!(mutator.switch(RUNNABLE), NATIVE);
        assert_eq!(mutator.observed.swap(-1, Relaxed), RUNNABLE);
        assert_eq!(mutator.switch(RUNNABLE), RUNNABLE);
        assert_eq!(mutator.switch(NATIVE), RUNNABLE);
        Kotlin_Rust_deactivateSafePoints();
        assert_eq!(mutator.switch(RUNNABLE), NATIVE);
        assert_eq!(mutator.observed.load(Relaxed), -1);
    }

    #[test]
    fn a_collector_that_skips_a_native_thread_cannot_miss_its_reentry() {
        let _guard = TEST_LOCK.lock().unwrap();
        let mutator = Mutator::new();
        let barrier = Barrier::new(2);
        const ROUNDS: usize = 1024;
        thread::scope(|scope| {
            scope.spawn(|| {
                for _ in 0..ROUNDS {
                    barrier.wait();
                    mutator.switch(RUNNABLE);
                    barrier.wait();
                }
            });
            let mut missed = false;
            for _ in 0..ROUNDS {
                mutator.switch(NATIVE);
                mutator.observed.store(-1, Relaxed);
                barrier.wait();
                Kotlin_Rust_activateSafePoints();
                let skipped = mutator.state.load(SeqCst) == NATIVE;
                barrier.wait();
                missed |= skipped && mutator.observed.load(Relaxed) != RUNNABLE;
                Kotlin_Rust_deactivateSafePoints();
            }
            assert!(!missed);
        });
    }
}
