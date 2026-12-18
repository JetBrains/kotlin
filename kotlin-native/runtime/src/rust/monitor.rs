/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! A non-recursive monitor. Uncontended entry and exit need one atomic operation
//! and stay in the runnable state. Blocking, deadlines and thread state changes
//! are confined to the platform adapter in cpp/Monitor.cpp.
use core::sync::atomic::{AtomicU32, Ordering::*};

const FREE: u32 = 0;
const HELD: u32 = 1;
const CONTENDED: u32 = 2;

extern "C-unwind" {
    fn Kotlin_Rust_parkOnMonitor(monitor: *mut u32);
    fn Kotlin_Rust_releaseContendedMonitor(monitor: *mut u32);
}

#[inline]
fn try_enter(state: &AtomicU32) -> bool {
    state.compare_exchange(FREE, HELD, Acquire, Relaxed).is_ok()
}

#[inline]
fn try_leave(state: &AtomicU32) -> bool {
    state.compare_exchange(HELD, FREE, Release, Relaxed).is_ok()
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Monitor_enter(monitor: *mut u32) {
    if !try_enter(AtomicU32::from_ptr(monitor)) {
        enter_slow(monitor);
    }
}

#[cold]
#[inline(never)]
unsafe fn enter_slow(monitor: *mut u32) {
    let state = AtomicU32::from_ptr(monitor);
    // Spin only for short uncontended handoffs. Once another thread has
    // requested a wakeup, join the waiters without bouncing the cache line.
    for _ in 0..8 {
        match state.load(Relaxed) {
            CONTENDED => break,
            FREE if try_enter(state) => return,
            _ => core::hint::spin_loop(),
        }
    }
    Kotlin_Rust_parkOnMonitor(monitor);
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Monitor_leave(monitor: *mut u32) {
    if !try_leave(AtomicU32::from_ptr(monitor)) {
        Kotlin_Rust_releaseContendedMonitor(monitor);
    }
}

// Both operations below happen under the same queue mutex. A waiting thread
// marks the owner before parking. If a release beat it, the exchange itself
// acquires ownership. Keep the wakeup obligation for any remaining waiters.
#[no_mangle]
extern "C" fn Kotlin_Rust_tryEnterContended(state: &AtomicU32) -> bool {
    state.swap(CONTENDED, Acquire) == FREE
}

#[no_mangle]
extern "C" fn Kotlin_Rust_releaseForWait(state: &AtomicU32) -> bool {
    state.swap(FREE, Release) == CONTENDED
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn release_cannot_miss_a_waiter() {
        let state = AtomicU32::new(FREE);
        assert!(try_enter(&state));
        assert!(!Kotlin_Rust_tryEnterContended(&state));
        assert!(!try_leave(&state));
        assert!(Kotlin_Rust_releaseForWait(&state));
        assert!(Kotlin_Rust_tryEnterContended(&state));
        assert!(!try_enter(&state));
        assert!(Kotlin_Rust_releaseForWait(&state));

        // The owner released the lock while the waiter was still spinning.
        assert!(try_enter(&state));
        assert!(try_leave(&state));
        assert!(Kotlin_Rust_tryEnterContended(&state));
        assert!(Kotlin_Rust_releaseForWait(&state));

        // A condition wait without an entry waiter releases without a wakeup.
        assert!(try_enter(&state));
        assert!(!Kotlin_Rust_releaseForWait(&state));
        assert!(try_enter(&state));
    }
}
