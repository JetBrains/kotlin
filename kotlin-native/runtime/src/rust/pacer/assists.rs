/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Under high allocation pressure mutators pause in native state until the
//! requested collection completes. Count only those actually assisting this
//! scheduler. No registry lock, per-thread list or allocation on the poll,
//! request, wait or completion paths.

use crate::safepoint::{Kotlin_Rust_activateSafePoints, Kotlin_Rust_deactivateSafePoints};
use crate::sync::{Condvar, Mutex};
use core::sync::atomic::{AtomicI64, AtomicUsize, Ordering::*};

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

struct Assists {
    requested: AtomicI64,
    completed: AtomicI64,
    lock: Mutex,
    changed: Condvar,
    drained: Condvar,
    // These counts are only accessed under lock. A completion moves all
    // enrolled waiters into draining. Later arrivals join the next cohort.
    enrolled: AtomicUsize,
    draining: AtomicUsize,
}

#[export_name = "Kotlin_RustAssists_Create"]
unsafe extern "C" fn create() -> *mut Assists {
    let owner = malloc(size_of::<Assists>()).cast::<Assists>();
    if owner.is_null() {
        abort();
    }
    owner.write(Assists {
        requested: AtomicI64::new(0),
        completed: AtomicI64::new(0),
        lock: Mutex::new(),
        changed: Condvar::new(),
        drained: Condvar::new(),
        enrolled: AtomicUsize::new(0),
        draining: AtomicUsize::new(0),
    });
    (*owner).lock.init();
    (*owner).changed.init();
    (*owner).drained.init();
    owner
}

// The scheduler outlives all of its users, including the last collector.
#[export_name = "Kotlin_RustAssists_Destroy"]
unsafe extern "C" fn destroy(owner: *mut Assists) {
    if pending(&*owner) != 0 {
        Kotlin_Rust_deactivateSafePoints();
    }
    (*owner).drained.destroy();
    (*owner).changed.destroy();
    (*owner).lock.destroy();
    free(owner.cast());
}

#[export_name = "Kotlin_RustAssists_Requested"]
extern "C" fn requested(owner: &Assists) -> i64 {
    owner.requested.load(Acquire)
}

#[export_name = "Kotlin_RustAssists_Pending"]
extern "C" fn pending(owner: &Assists) -> i64 {
    let epoch = requested(owner);
    if epoch > owner.completed.load(Acquire) {
        epoch
    } else {
        0
    }
}

#[export_name = "Kotlin_RustAssists_Request"]
extern "C" fn request(owner: &Assists, epoch: i64) {
    let _guard = owner.lock.lock();
    let old = owner.requested.load(Relaxed);
    if epoch > old {
        owner.requested.store(epoch, Release);
        let done = owner.completed.load(Relaxed);
        if old <= done && epoch > done {
            Kotlin_Rust_activateSafePoints();
        }
    }
}

// The caller has already entered native state. Completion may have won
// before enrollment. In that case there is nothing to acknowledge.
#[export_name = "Kotlin_RustAssists_Wait"]
extern "C" fn wait(owner: &Assists, epoch: i64) {
    let guard = owner.lock.lock();
    let mut previous = owner.completed.load(Relaxed);
    while previous < epoch {
        let count = owner.enrolled.load(Relaxed);
        owner.enrolled.store(count + 1, Relaxed);
        while owner.completed.load(Relaxed) == previous {
            owner.changed.wait(&guard);
        }
        let remaining = owner.draining.load(Relaxed) - 1;
        owner.draining.store(remaining, Relaxed);
        if remaining == 0 {
            owner.drained.notify_one();
        }
        // A request can be several epochs ahead. Re-enroll under the
        // same lock without returning to runnable state in between.
        previous = owner.completed.load(Relaxed);
    }
}

// The sole collector completes one epoch at a time. Wait for mutators to
// acknowledge the release before the next collection may start. They do
// not have to re-enter Kotlin first (an independent suspension may win).
#[export_name = "Kotlin_RustAssists_Complete"]
extern "C" fn complete(owner: &Assists, epoch: i64) {
    let guard = owner.lock.lock();
    let previous = owner.completed.load(Relaxed);
    if epoch <= previous {
        unsafe { abort() };
    }
    owner.completed.store(epoch, Release);
    let target = owner.requested.load(Relaxed);
    if target > previous && target <= epoch {
        Kotlin_Rust_deactivateSafePoints();
    }
    let count = owner.enrolled.load(Relaxed);
    if count != 0 {
        owner.draining.store(count, Relaxed);
        owner.enrolled.store(0, Relaxed);
        owner.changed.notify_all();
        while owner.draining.load(Relaxed) != 0 {
            owner.drained.wait(&guard);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::safepoint::{tests::TEST_LOCK, Kotlin_Rust_safePointsActive};
    use std::{sync::Barrier, thread};

    fn enrolled(owner: &Assists) -> usize {
        let _guard = owner.lock.lock();
        owner.enrolled.load(Relaxed)
    }

    #[test]
    fn nested_and_late_requests_release_only_their_own_activation() {
        let _guard = TEST_LOCK.lock().unwrap();
        let ptr = unsafe { create() };
        let owner = unsafe { &*ptr };
        assert_eq!(pending(owner), 0);
        Kotlin_Rust_activateSafePoints();
        request(owner, 1);
        request(owner, 3);
        request(owner, 2);
        complete(owner, 1);
        wait(owner, 1); // The earlier completion won the enrollment race.
        assert_eq!(pending(owner), 3);
        complete(owner, 2);
        complete(owner, 3);
        request(owner, 3);
        assert_eq!(pending(owner), 0);
        assert!(Kotlin_Rust_safePointsActive());
        Kotlin_Rust_deactivateSafePoints();
        assert!(!Kotlin_Rust_safePointsActive());
        request(owner, 4);
        assert!(Kotlin_Rust_safePointsActive());
        unsafe { destroy(ptr) };
        assert!(!Kotlin_Rust_safePointsActive());
    }

    #[test]
    fn completion_drains_current_waiters_and_keeps_future_epochs_parked() {
        let _guard = TEST_LOCK.lock().unwrap();
        let ptr = unsafe { create() };
        let owner = unsafe { &*ptr };
        thread::scope(|scope| {
            for epoch in 1..=4 {
                request(owner, epoch);
                scope.spawn(move || {
                    wait(owner, epoch);
                    assert!(owner.completed.load(Acquire) >= epoch);
                });
            }
            while enrolled(owner) < 4 {
                thread::yield_now();
            }
            for epoch in 1..=4 {
                complete(owner, epoch);
                assert_eq!(enrolled(owner), 4 - epoch as usize);
                assert_eq!(Kotlin_Rust_safePointsActive(), epoch != 4);
            }
        });
        unsafe { destroy(ptr) };
    }

    #[test]
    fn racing_requests_and_completion_leave_no_waiters_or_activations() {
        let _guard = TEST_LOCK.lock().unwrap();
        let ptr = unsafe { create() };
        let owner = unsafe { &*ptr };
        let start = Barrier::new(5);
        thread::scope(|scope| {
            for _ in 0..4 {
                scope.spawn(|| {
                    for epoch in 1..=256 {
                        start.wait();
                        request(owner, epoch);
                        if let target @ 1.. = pending(owner) {
                            wait(owner, target);
                        }
                    }
                });
            }
            for epoch in 1..=256 {
                start.wait();
                complete(owner, epoch);
            }
        });
        assert_eq!(enrolled(owner), 0);
        assert_eq!(pending(owner), 0);
        assert!(!Kotlin_Rust_safePointsActive());
        unsafe { destroy(ptr) };
    }
}
