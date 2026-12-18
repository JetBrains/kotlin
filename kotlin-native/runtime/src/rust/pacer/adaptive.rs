/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Adaptive scheduling. The collector owns the clock, so an idle wait
//! doubles as the timer. Manual and aggressive schedulers do not register
//! an adaptive instance and can sleep indefinitely between requests.

use super::{heap_pressure, reset_pacer, Pacer, NONE, PAUSE, UPDATING};
use core::ptr;
use core::sync::atomic::{AtomicI64, AtomicPtr, Ordering::*};

const BUSY: i64 = -1;
const MANUAL: usize = usize::MAX;
const TIMER: usize = MANUAL - 1;

#[repr(C)]
struct Adaptive {
    heap: Pacer,
    pending: AtomicI64,
    started_us: AtomicI64,
    deadline_us: AtomicI64,
    // These callbacks are bound to the C++ scheduler instance. Production
    // uses the runtime clock. Scheduler tests inject the manual clock.
    context: *mut u8,
    interval_us: *const AtomicI64,
    now_us: extern "C" fn() -> i64,
    in_background: extern "C" fn() -> bool,
    assists_enabled: unsafe extern "C" fn(*mut u8) -> bool,
    schedule: unsafe extern "C" fn(*mut u8, usize) -> i64,
    assist: unsafe extern "C" fn(*mut u8, i64),
}

const _: () = {
    assert!(core::mem::size_of::<Adaptive>() == 104);
    assert!(core::mem::offset_of!(Adaptive, context) == 48);
    assert!(core::mem::align_of::<Adaptive>() == 8);
};

static TIMER_OWNER: AtomicPtr<Adaptive> = AtomicPtr::new(ptr::null_mut());

// Only the global scheduler installs itself. GlobalData is initialized
// before the collector runs and lives until process exit.
#[no_mangle]
extern "C" fn Kotlin_Rust_installTimer(owner: *mut Adaptive) {
    TIMER_OWNER.store(owner, Release);
}

pub(crate) fn next_timeout_us() -> Option<u64> {
    let owner = TIMER_OWNER.load(Acquire);
    unsafe { owner.as_ref().map(Adaptive::poll_timer) }
}

#[cfg(not(test))]
extern "C" {
    fn Kotlin_Rust_yieldWhileScheduling();
}

// The low bits of the heap state already coalesce allocation reports.
// Serialize only scheduling and epoch completion, never ordinary reports.
// The callback only requests a ticket and must not wait for collection.
fn reserve(pending: &AtomicI64) -> i64 {
    let mut spins = 32;
    let mut epoch = pending.load(Acquire);
    loop {
        if epoch == BUSY {
            if spins > 0 {
                core::hint::spin_loop();
                spins -= 1;
            } else {
                #[cfg(not(test))]
                unsafe {
                    Kotlin_Rust_yieldWhileScheduling();
                }
                #[cfg(test)]
                std::thread::yield_now();
            }
            epoch = pending.load(Acquire);
        } else {
            match pending.compare_exchange_weak(epoch, BUSY, Acquire, Acquire) {
                Ok(_) => return epoch,
                Err(actual) => epoch = actual,
            }
        }
    }
}

impl Adaptive {
    // At most one automatic request while a collection is pending or
    // running. Explicit collections must always ask for a fresh snapshot.
    fn request(&self, reason: usize, generation: Option<usize>) -> i64 {
        let pending = reserve(&self.pending);
        if let Some(old) = generation {
            let state = self.heap.state.load(Relaxed);
            if state & !UPDATING != old {
                // A threshold reset overtook this allocation report.
                self.pending.store(pending, Release);
                return 0;
            }
            // Once the soft limit fires only the hard limit matters. Nothing
            // can escalate a pause. Publish this under the same reservation
            // as reset_pacer so an old report cannot hide a new trigger.
            let next = if state & UPDATING == PAUSE as usize {
                usize::MAX
            } else {
                self.heap.target.load(Relaxed)
            };
            self.heap.trigger.store(next, Relaxed);
        }
        let epoch = if pending == 0 || (generation.is_none() && reason == MANUAL) {
            unsafe { (self.schedule)(self.context, reason) }
        } else {
            pending
        };
        self.pending.store(epoch, Release);
        epoch
    }

    fn interval(&self) -> i64 {
        unsafe { (*self.interval_us).load(Relaxed).max(0) }
    }

    fn restart(&self) {
        let start = (self.now_us)();
        self.started_us.store(start, Relaxed);
        self.deadline_us
            .store(start.saturating_add(self.interval()), Relaxed);
    }

    fn skip_elapsed_ticks(&self) {
        // A separate timer would have coalesced any tick during the
        // collection with the active epoch. Keep the next tick on cadence
        // instead of running back-to-back collections after a long sweep.
        let now = (self.now_us)();
        let deadline = self.deadline_us.load(Relaxed);
        if now >= deadline {
            let period = deadline.saturating_sub(self.started_us.load(Relaxed));
            if period > 0 {
                let delay = period - now.saturating_sub(deadline) % period;
                self.deadline_us.store(now.saturating_add(delay), Relaxed);
            }
        }
    }

    fn poll_timer(&self) -> u64 {
        let now = (self.now_us)();
        let interval = self.interval();
        // Honor an interval increase while the collector was asleep. A
        // shortened interval takes effect no later than the previous tick.
        let earliest = self.started_us.load(Relaxed).saturating_add(interval);
        let deadline = self.deadline_us.load(Relaxed).max(earliest);
        if deadline > now {
            return deadline.saturating_sub(now) as u64;
        }
        // Keep polling in the background without scheduling. A zero interval
        // is allowed. Avoid a busy loop while an application is inactive.
        let retry = if interval == 0 { 1000 } else { interval };
        self.deadline_us.store(now.saturating_add(retry), Relaxed);
        if (self.in_background)() {
            return retry as u64;
        }
        self.request(TIMER, None);
        0
    }
}

#[no_mangle]
extern "C" fn Kotlin_Rust_timerDelay(scheduler: &Adaptive) -> u64 {
    scheduler.poll_timer()
}

#[no_mangle]
extern "C" fn Kotlin_Rust_schedulerStart(scheduler: &Adaptive) {
    scheduler.restart();
}

#[no_mangle]
extern "C" fn Kotlin_Rust_scheduleManually(scheduler: &Adaptive) -> i64 {
    scheduler.request(MANUAL, None)
}

#[no_mangle]
extern "C" fn Kotlin_Rust_allocatedBytes(scheduler: &Adaptive, bytes: usize) {
    // Most reports need a single load. Keep the scheduling callbacks and
    // their stack frame off that path. Recheck both limits on the slow path
    // in case a new epoch started after this optimistic read.
    if bytes >= scheduler.heap.trigger.load(Relaxed) {
        report_pressure(scheduler, bytes);
    }
}

// Match the caller's non-unwinding ABI so this compiles to a tail call.
#[cold]
#[inline(never)]
extern "C" fn report_pressure(scheduler: &Adaptive, bytes: usize) {
    let (pressure, generation) = heap_pressure(&scheduler.heap, bytes, || unsafe {
        (scheduler.assists_enabled)(scheduler.context)
    });
    if pressure != NONE {
        let epoch = scheduler.request(bytes, Some(generation));
        if pressure == PAUSE && epoch > 0 {
            unsafe { (scheduler.assist)(scheduler.context, epoch) };
        }
    }
}

#[no_mangle]
extern "C" fn Kotlin_Rust_schedulerFinish(
    scheduler: &Adaptive,
    epoch: i64,
    live: usize,
    target: usize,
    utilization: f64,
    min: usize,
    max: usize,
    coefficient: f64,
) -> usize {
    if epoch != 0 {
        scheduler.skip_elapsed_ticks();
    }
    let pending = reserve(&scheduler.pending);
    let next = reset_pacer(
        &scheduler.heap,
        live,
        target,
        utilization,
        min,
        max,
        coefficient,
    );
    scheduler
        .pending
        .store(if pending > epoch { pending } else { 0 }, Release);
    next
}
