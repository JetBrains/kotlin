/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One collector consumes a coalesced stream of requests. The first pause
//! commits the snapshot boundary, so requests after it need another epoch
//! even when the previous sweep or finalizers have not finished.

use super::{concurrent, roots::ThreadRoots, KRef};
use crate::runtime::yield_thread;
use core::ffi::c_char;
use core::sync::atomic::{AtomicI32, AtomicI64, AtomicUsize, Ordering::*};

const SHUTDOWN: i64 = -1;

// Layout checked in GCImpl.hpp. The runtime supplies the blocking primitives.
// Each counter has a separate queue so waking the marker never wakes callers
// waiting for collection or finalization.
#[repr(C)]
struct Event {
    value: AtomicI64,
    waiters: *mut u8,
}

#[repr(C)]
struct Epochs {
    requests: Event,
    finished: Event,
    finalized: Event,
}

extern "C" {
    fn Kotlin_rust_gc_park(event: &Event, minimum: i64);
    fn Kotlin_rust_gc_wake(event: &Event);

    pub(super) fn Kotlin_rust_gc_suspend(handle: *mut u8, reason: *const c_char);
    fn Kotlin_rust_gc_resume(handle: *mut u8);
    fn Kotlin_rust_gc_onStart(collector: *mut u8);
    fn Kotlin_rust_gc_withMarkScope(handle: *mut u8, head: KRef) -> bool;
    fn Kotlin_rust_gc_processWeaks(handle: *mut u8);
    fn Kotlin_rust_gc_detach(collector: *mut u8);
    fn Kotlin_rust_gc_sweep(collector: *mut u8, handle: *mut u8);
    fn Kotlin_rust_gc_finalize(collector: *mut u8, handle: *mut u8);
}

impl Event {
    fn wait(&self, minimum: i64) -> i64 {
        let value = self.value.load(Acquire);
        if value >= minimum || value == SHUTDOWN {
            return value;
        }
        // The slow path rechecks the predicate under the queue lock.
        unsafe { Kotlin_rust_gc_park(self, minimum) };
        self.value.load(Acquire)
    }

    fn advance(&self, epoch: i64) {
        let _ = self.value.fetch_update(Release, Relaxed, |old| {
            (old != SHUTDOWN && old < epoch).then_some(epoch)
        });
        unsafe { Kotlin_rust_gc_wake(self) };
    }

    fn shutdown(&self) {
        self.value.store(SHUTDOWN, Release);
        unsafe { Kotlin_rust_gc_wake(self) };
    }
}

// Encode the last started epoch in the high bits and the presence of a
// request in the low bit. A single atomic RMW orders requests against the
// snapshot boundary. No mutex or broadcast is needed in the first pause.
fn request(state: &AtomicI64) -> (i64, bool) {
    let old = state.fetch_or(1, AcqRel);
    ((old >> 1) + 1, old & 1 == 0)
}

fn start(state: &AtomicI64, epoch: i64) {
    // Preserve shutdown even if it races a collection already in flight.
    let _ = state.compare_exchange(epoch * 2 - 1, epoch * 2, AcqRel, Relaxed);
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_schedule(epochs: &Epochs) -> i64 {
    let (epoch, notify) = request(&epochs.requests.value);
    if notify {
        unsafe { Kotlin_rust_gc_wake(&epochs.requests) };
    }
    epoch
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_next(epochs: &Epochs) -> i64 {
    let last = epochs.finished.value.load(Relaxed);
    let request = epochs.requests.wait(last * 2 + 1);
    // SHUTDOWN is -1, so it maps to the reserved epoch zero.
    (request >> 1) + 1
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_waitFinished(epochs: &Epochs, epoch: i64) {
    epochs.finished.wait(epoch);
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_waitFinalized(epochs: &Epochs, epoch: i64) {
    epochs.finalized.wait(epoch);
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_finalized(epochs: &Epochs, epoch: i64) {
    epochs.finalized.advance(epoch);
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_shutdown(epochs: &Epochs) {
    epochs.requests.shutdown();
    epochs.finished.shutdown();
    epochs.finalized.shutdown();
}

// The only writer is the collector. Set the low bit before waiting for
// readers so a stream of unrelated native releases cannot starve the scan.
// Readers hold the ticket across a single RC decrement attempt. Runnable
// threads use the ordinary deletion barrier and never wait here.
struct NativeReleases(AtomicUsize);

static EXTERNAL: NativeReleases = NativeReleases(AtomicUsize::new(0));

impl NativeReleases {
    fn enter(&self) {
        let mut state = self.0.load(Relaxed);
        loop {
            if state & 1 != 0 {
                yield_thread();
                state = self.0.load(Relaxed);
                continue;
            }
            match self
                .0
                .compare_exchange_weak(state, state + 2, Acquire, Relaxed)
            {
                Ok(_) => return,
                Err(actual) => state = actual,
            }
        }
    }

    fn leave(&self) {
        self.0.fetch_sub(2, Release);
    }

    fn begin_scan(&self) {
        if self.0.fetch_or(1, AcqRel) != 0 {
            while self.0.load(Acquire) != 1 {
                yield_thread();
            }
        }
    }

    fn end_scan(&self) {
        self.0.store(0, Release);
    }
}

// Native threads (including TLS destructors) must never touch a heap object.
// Drop admission even on contention and let the caller retry with the new RC.
#[inline]
pub(crate) fn release_native(count: &AtomicI32) -> Result<i32, i32> {
    EXTERNAL.enter();
    let result = count.compare_exchange(1, 0, Release, Relaxed);
    EXTERNAL.leave();
    result
}

// Called before the collector takes any locks to scan regular globals.
pub(super) fn stable_roots_scanned() {
    if concurrent::concurrent() {
        EXTERNAL.end_scan();
    }
}

// The calling utility thread holds the runtime's GC lock. The collector
// and statistics handle are borrowed until the finalizer batch is submitted.
#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_rust_gc_collect(
    collector: *mut u8,
    handle: *mut u8,
    epochs: &Epochs,
    epoch: i64,
) {
    let concurrent = concurrent::concurrent();
    let mut snapshot = ThreadRoots::new();
    // Reset the adaptive timer while mutators are running. Its condition
    // variable and clock are independent of the snapshot. Commit the epoch
    // only after suspension so earlier requests still coalesce.
    Kotlin_rust_gc_onStart(collector);
    Kotlin_rust_gc_suspend(handle, c"GC stop the world: mark".as_ptr());
    start(&epochs.requests.value, epoch);
    #[cfg(not(test))]
    snapshot.capture(handle);

    if concurrent {
        // Native threads cannot see safepoints. Exclude final releases
        // until stable_roots_scanned, before scanning ordinary globals.
        EXTERNAL.begin_scan();
        concurrent::begin();
        Kotlin_rust_gc_resume(handle);
    }
    let head = super::roots::scan_globals(handle, snapshot.enqueue());

    // Marking can already have requested the second pause when producers
    // are still busy at the retry limit or weak processing is synchronous.
    let suspended = Kotlin_rust_gc_withMarkScope(handle, head);
    Kotlin_rust_gc_processWeaks(handle);
    if concurrent {
        if !suspended {
            Kotlin_rust_gc_suspend(handle, c"GC stop the world: prepare to sweep".as_ptr());
        }
        concurrent::end();
    }

    // No detached page may remain in a mutator's allocation cache.
    Kotlin_rust_gc_detach(collector);
    if concurrent {
        Kotlin_rust_gc_resume(handle);
    }
    Kotlin_rust_gc_sweep(collector, handle);
    if !concurrent {
        Kotlin_rust_gc_resume(handle);
    }
    epochs.finished.advance(epoch);
    Kotlin_rust_gc_finalize(collector, handle);
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{sync::Barrier, thread};

    #[test]
    fn pending_scan_excludes_late_native_releases() {
        let releases = NativeReleases(AtomicUsize::new(0));
        releases.enter();
        thread::scope(|scope| {
            let collector = scope.spawn(|| {
                releases.begin_scan();
                assert_eq!(releases.0.load(Acquire), 1);
                releases.end_scan();
            });
            while releases.0.load(Acquire) & 1 == 0 {
                thread::yield_now();
            }
            assert_eq!(releases.0.load(Acquire), 3);
            let late = scope.spawn(|| {
                releases.enter();
                assert_eq!(releases.0.load(Acquire), 2);
                releases.leave();
            });
            releases.leave();
            collector.join().unwrap();
            late.join().unwrap();
        });
        assert_eq!(releases.0.load(Acquire), 0);
    }

    #[test]
    fn requests_coalesce_only_until_start() {
        let state = AtomicI64::new(0);
        let mut wakes = 0;
        thread::scope(|scope| {
            let callers: [_; 8] = core::array::from_fn(|_| scope.spawn(|| request(&state)));
            for caller in callers {
                let (epoch, notify) = caller.join().unwrap();
                assert_eq!(epoch, 1);
                wakes += notify as usize;
            }
        });
        assert_eq!(wakes, 1);
        start(&state, 1);
        assert_eq!(request(&state), (2, true));
        assert_eq!(request(&state), (2, false));
    }

    #[test]
    fn racing_request_is_served_now_or_left_pending_for_the_next_epoch() {
        let state = AtomicI64::new(0);
        let barrier = Barrier::new(2);
        thread::scope(|scope| {
            let caller = scope.spawn(|| {
                for epoch in 1..=1024 {
                    barrier.wait();
                    let (requested, notify) = request(&state);
                    barrier.wait();
                    assert_eq!(requested, epoch + notify as i64);
                    assert_eq!(state.load(Acquire), 2 * epoch + notify as i64);
                    barrier.wait();
                }
            });
            for epoch in 1..=1024 {
                assert_eq!(request(&state).0, epoch);
                barrier.wait();
                start(&state, epoch);
                barrier.wait();
                barrier.wait();
            }
            caller.join().unwrap();
        });
    }

    #[test]
    fn shutdown_cannot_be_undone_by_an_inflight_epoch() {
        let state = AtomicI64::new(0);
        assert_eq!(request(&state), (1, true));
        state.store(SHUTDOWN, Release);
        start(&state, 1);
        assert_eq!(request(&state), (0, false));
        assert_eq!(state.load(Acquire), SHUTDOWN);
    }
}
