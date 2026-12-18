/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! All policies use one request queue and the same manual request API.
//! Adaptive and aggressive modes share allocation pacing and assists. Only
//! the adaptive collector uses an idle wait as a timer.

use super::aggressive::Tracker;
use super::config::Config;
use super::{assists, heap_pressure, reset_pacer, Pacer, NONE, PAUSE, UPDATING};
use crate::logging::{enabled, log, DEBUG, GC, GC_SCHEDULER, INFO, PAUSE as PAUSE_TAG, WARNING};
use crate::safepoint::{suspension, NATIVE};
use crate::{gc, platform};
use core::ptr;
use core::sync::atomic::{AtomicI32, AtomicI64, AtomicPtr, Ordering::*};

extern "C" {
    fn malloc(bytes: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
    #[cfg(not(test))]
    fn Kotlin_Rust_standaloneThreadState() -> *const AtomicI32;
}

const BUSY: i64 = -1;

// The default 90% trigger leaves a tenth of the target for concurrent work.
// Bring that window up to 2 MiB for bursts, adding at most 25% of the target.
// Each report uses the same boundary. The heap counter resets for sweep,
// so this limits reported pressure rather than total bytes allocated.
fn burst_limit(target: usize) -> usize {
    let reserve = (target / 4).min((2usize * 1024 * 1024).saturating_sub(target / 10));
    target.saturating_add(reserve).min(i64::MAX as usize)
}

#[repr(C)]
enum Request {
    Manual,
    Site,
    Timer,
    Allocation { bytes: usize, generation: usize },
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Policy {
    Adaptive,
    Manual,
    Aggressive,
}

pub(crate) struct Scheduler {
    policy: Policy,
    sites: Tracker,
    heap: Pacer,
    pending: AtomicI64,
    started_us: AtomicI64,
    deadline_us: AtomicI64,
    config: *const Config,
    app_state: *const AtomicI32,
    // Only isolated scheduler tests substitute a manual clock and tickets.
    test_context: *mut u8,
    test_clock: Option<extern "C" fn() -> i64>,
    test_schedule: Option<unsafe extern "C" fn(*mut u8) -> i64>,
    assists: assists::Assists,
}

// Shared config and app state contain only atomics. The injected test
// clock is thread-safe. Ticket callbacks run under the pending reservation.
unsafe impl Sync for Scheduler {}

static GLOBAL: AtomicPtr<Scheduler> = AtomicPtr::new(ptr::null_mut());

// The scheduler is pinned before the first POSIX primitive is initialized.
// Its borrowed config, app status and optional test hooks outlive all users.
#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_schedulerCreate(
    policy: u32,
    config: *const Config,
    app_state: *const AtomicI32,
    test_context: *mut u8,
    test_clock: Option<extern "C" fn() -> i64>,
    test_schedule: Option<unsafe extern "C" fn(*mut u8) -> i64>,
) -> *mut Scheduler {
    let owner = malloc(size_of::<Scheduler>()).cast::<Scheduler>();
    if owner.is_null() {
        abort();
    }
    // The RustPolicy values are fixed in RustPacer.hpp.
    let policy = match policy {
        0 => Policy::Adaptive,
        1 => Policy::Manual,
        2 => Policy::Aggressive,
        _ => abort(),
    };
    owner.write(Scheduler {
        policy,
        sites: Tracker::new(),
        heap: Pacer::default(),
        pending: AtomicI64::new(0),
        started_us: AtomicI64::new(0),
        deadline_us: AtomicI64::new(0),
        config,
        app_state,
        test_context,
        test_clock,
        test_schedule,
        assists: assists::Assists::new(),
    });
    let scheduler = &*owner;
    if policy != Policy::Manual {
        scheduler.assists.init();
        scheduler.reset(0, false, 0);
    }
    match policy {
        Policy::Adaptive => {
            scheduler.restart();
            log!(INFO, [GC], "Adaptive GC scheduler initialized");
        }
        Policy::Manual => log!(INFO, [GC], "Manual GC scheduler initialized"),
        Policy::Aggressive => {
            scheduler.sites.init();
            crate::safepoint::Kotlin_Rust_activateSafePoints();
            log!(INFO, [GC], "Aggressive GC scheduler initialized");
        }
    }
    owner
}

#[no_mangle]
unsafe extern "C" fn Kotlin_Rust_schedulerDestroy(owner: *mut Scheduler) {
    if (*owner).policy == Policy::Aggressive {
        crate::safepoint::Kotlin_Rust_deactivateSafePoints();
        (*owner).sites.destroy();
    }
    if (*owner).policy != Policy::Manual {
        (*owner).assists.destroy();
    }
    free(owner.cast());
}

// Only the process-lifetime scheduler installs itself. The heap and
// collector can each cache this pointer before their first operation.
#[no_mangle]
extern "C" fn Kotlin_Rust_schedulerInstall(owner: *mut Scheduler) {
    GLOBAL.store(owner, Release);
}

pub(crate) fn current() -> Option<&'static Scheduler> {
    unsafe { GLOBAL.load(Acquire).as_ref() }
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
                crate::runtime::yield_thread();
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

impl Scheduler {
    // Timer and pressure coalesce with a running collection. Both explicit
    // requests and newly observed sites ask for a fresh snapshot.
    extern "C" fn request(&self, reason: Request) -> i64 {
        let pending = reserve(&self.pending);
        if let Request::Allocation { generation, .. } = reason {
            let state = self.heap.state.load(Relaxed);
            if state & !UPDATING != generation {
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
        if pending != 0 && matches!(reason, Request::Timer | Request::Allocation { .. }) {
            self.pending.store(pending, Release);
            return pending;
        }
        let epoch = match self.test_schedule {
            Some(schedule) => unsafe { schedule(self.test_context) },
            None => gc::cycle::schedule(),
        };
        self.pending.store(epoch, Release);
        match reason {
            Request::Site => log!(INFO, [GC_SCHEDULER], "Scheduling GC by safepoint"),
            Request::Manual if self.policy == Policy::Manual => {
                log!(INFO, [GC], "Scheduling GC manually")
            }
            Request::Manual => log!(INFO, [GC_SCHEDULER], "Scheduling GC manually"),
            Request::Timer => log!(INFO, [GC_SCHEDULER], "Scheduling GC by timer"),
            Request::Allocation { bytes, .. } => log!(
                INFO,
                [GC_SCHEDULER],
                "Scheduling GC by allocation: total allocated %llu bytes",
                bytes
            ),
        }
        epoch
    }

    fn config(&self) -> &Config {
        unsafe { &*self.config }
    }

    // Keep these defaults in sync with GCSchedulerConfig.hpp. Use the same
    // sampled settings for eligibility and for the next pair of thresholds.
    fn default_cms(&self, min: usize, utilization: f64, trigger: f64) -> bool {
        self.policy == Policy::Adaptive
            && gc::is_concurrent()
            && min == 5 * 1024 * 1024
            && utilization == 0.5
            && trigger == 0.9
    }

    // Called only at or above the target. Recheck on each oversized report
    // so enabling assists explicitly takes effect even during a collection.
    fn should_assist(&self, bytes: usize) -> bool {
        let config = self.config();
        config.assists_enabled_if(|| {
            // Read the target from this generation of the pacer. The config
            // mirror can still refer to the previous collection during reset.
            bytes >= burst_limit(self.heap.target.load(Relaxed))
                || !self.default_cms(
                    config.min.load(Relaxed) as usize,
                    f64::from_bits(config.utilization.load(Relaxed)),
                    f64::from_bits(config.trigger.load(Relaxed)),
                )
        })
    }

    fn reset(&self, live: usize, tune: bool, reserved: usize) {
        let config = self.config();
        let utilization = if tune {
            f64::from_bits(config.utilization.load(Relaxed))
        } else {
            0.0
        };
        let mut min = config.min.load(Relaxed) as usize;
        let max = config.max.load(Relaxed) as usize;
        let trigger = f64::from_bits(config.trigger.load(Relaxed));
        // Small, allocation-driven heaps can reach the next trigger while
        // still holding reusable pages from this sweep. Let the next target
        // use some of that capacity, bounded by the same burst allowance as
        // assists. At the default 50% utilization, twice the live bytes is
        // the uncapped target. Recomputing from live bytes prevents compounding.
        if reserved > min
            && self.default_cms(min, utilization, trigger)
            && max == i64::MAX as usize
            && config.assists.load(Relaxed) == 0
            && self.heap.state.load(Relaxed) & UPDATING != 0
            && unsafe { (*self.app_state).load(Relaxed) } != 1
        {
            min = min.max(reserved.min(burst_limit(live.saturating_mul(2))));
        }
        let next = reset_pacer(
            &self.heap,
            live,
            config.target.load(Relaxed) as usize,
            utilization,
            min,
            max,
            trigger,
        );
        if tune {
            config.target.store(next as i64, SeqCst);
        }
    }

    fn finish(&self, epoch: i64, live: usize) {
        self.finish_sweep(epoch, live, 0);
    }

    pub(crate) extern "C" fn finish_sweep(&self, epoch: i64, live: usize, reserved: usize) {
        match self.policy {
            Policy::Manual => return,
            Policy::Adaptive => self.skip_elapsed_ticks(),
            Policy::Aggressive => {}
        }
        let pending = reserve(&self.pending);
        self.reset(live, self.config().auto_tune.load(Relaxed), reserved);
        self.pending
            .store(if pending > epoch { pending } else { 0 }, Release);
        assists::complete(&self.assists, epoch);
    }

    fn now_us(&self) -> i64 {
        match self.test_clock {
            Some(clock) => clock(),
            None => platform::now_ns() / 1000,
        }
    }

    fn interval(&self) -> i64 {
        self.config().interval_us.load(Relaxed).max(0)
    }

    pub(crate) fn restart(&self) {
        if self.policy != Policy::Adaptive {
            return;
        }
        let start = self.now_us();
        self.started_us.store(start, Relaxed);
        self.deadline_us
            .store(start.saturating_add(self.interval()), Relaxed);
    }

    fn skip_elapsed_ticks(&self) {
        // A separate timer would have coalesced any tick during the
        // collection with the active epoch. Keep the next tick on cadence
        // instead of running back-to-back collections after a long sweep.
        let now = self.now_us();
        let deadline = self.deadline_us.load(Relaxed);
        if now >= deadline {
            let period = deadline.saturating_sub(self.started_us.load(Relaxed));
            if period > 0 {
                let delay = period - now.saturating_sub(deadline) % period;
                self.deadline_us.store(now.saturating_add(delay), Relaxed);
            }
        }
    }

    pub(crate) fn next_timeout(&self) -> Option<u64> {
        (self.policy == Policy::Adaptive).then(|| self.poll_timer())
    }

    fn poll_timer(&self) -> u64 {
        let now = self.now_us();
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
        if unsafe { (*self.app_state).load(Relaxed) } == 1 {
            return retry as u64;
        }
        self.request(Request::Timer);
        0
    }
}

#[no_mangle]
extern "C" fn Kotlin_Rust_timerDelay(scheduler: &Scheduler) -> u64 {
    scheduler.poll_timer()
}

#[no_mangle]
extern "C" fn Kotlin_Rust_schedulerStart(scheduler: &Scheduler) {
    scheduler.restart();
}

#[no_mangle]
extern "C" fn Kotlin_Rust_schedulerFinish(scheduler: &Scheduler, epoch: i64, live: usize) {
    scheduler.finish(epoch, live);
}

#[no_mangle]
extern "C" fn Kotlin_Rust_scheduleManually(scheduler: &Scheduler) -> i64 {
    scheduler.request(Request::Manual)
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_GC_schedule(_: crate::KRef) {
    current()
        .unwrap_or_else(|| abort())
        .request(Request::Manual);
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_native_internal_GC_collect(_: crate::KRef) {
    let scheduler = current().unwrap_or_else(|| abort());
    let state = crate::runtime::attached_state(ptr::null_mut())
        .as_ref()
        .or_else(|| Kotlin_Rust_standaloneThreadState().as_ref());
    if let Some(state) = state {
        collect(scheduler, state, gc::cycle::wait_finalizers);
    } else {
        // An unregistered caller has no Kotlin roots to publish.
        gc::cycle::wait_finalizers(scheduler.request(Request::Manual));
    }
}

unsafe fn collect(scheduler: &Scheduler, state: &AtomicI32, wait_finalizers: impl FnOnce(i64)) {
    // Take the ticket before publishing native, just as a manual request
    // through the shared scheduler does. A later pause may already be in
    // progress when finalizers finish, so reenter through the normal poll.
    let epoch = scheduler.request(Request::Manual);
    let previous = state.swap(NATIVE, SeqCst);
    wait_finalizers(epoch);
    crate::safepoint::Kotlin_Rust_setThreadState(state, previous, ptr::null_mut());
}

#[no_mangle]
extern "C" fn Kotlin_Rust_allocatedBytes(scheduler: &Scheduler, bytes: usize) {
    allocated_bytes(scheduler, bytes);
}

#[inline]
pub(crate) fn allocated_bytes(scheduler: &Scheduler, bytes: usize) {
    // Recheck both limits on the slow path in case a new epoch started
    // after this optimistic read.
    match scheduler.policy {
        Policy::Manual => (),
        Policy::Aggressive if bytes < scheduler.heap.trigger.load(Relaxed) => {
            // Escalating from the soft to the hard boundary changes
            // trigger. Do not treat in-between allocations as new sites.
            if scheduler.heap.state.load(Relaxed) & UPDATING == NONE as usize {
                visit(scheduler);
            }
        }
        _ if bytes >= scheduler.heap.trigger.load(Relaxed) => report_pressure(scheduler, bytes),
        _ => (),
    }
}

#[cold]
#[inline(never)]
extern "C" fn report_pressure(scheduler: &Scheduler, bytes: usize) {
    let (pressure, generation) =
        heap_pressure(&scheduler.heap, bytes, || scheduler.should_assist(bytes));
    if pressure != NONE {
        let epoch = scheduler.request(Request::Allocation { bytes, generation });
        if pressure == PAUSE && epoch > 0 {
            log!(
                WARNING,
                [GC, GC_SCHEDULER],
                "Pausing the mutators until epoch %lld is done",
                epoch
            );
            // The request only activates polling. No safepoint or wait for
            // collection may run inside the short assists bookkeeping lock.
            platform::without_checks(|| assists::request(&scheduler.assists, epoch));
        }
    }
}

#[no_mangle]
extern "C" fn Kotlin_Rust_assistsRequested(scheduler: &Scheduler) -> i64 {
    assists::requested(&scheduler.assists)
}

pub(crate) extern "C" fn poll(scheduler: &Scheduler, state: &AtomicI32) {
    if scheduler.policy == Policy::Manual {
        return;
    }
    let epoch = assists::pending(&scheduler.assists);
    if epoch != 0 {
        wait_for_assists(&scheduler.assists, state, epoch);
    }
    if scheduler.policy == Policy::Aggressive {
        visit(scheduler);
    }
}

#[export_name = "Kotlin_Rust_schedulerVisit"]
extern "C" fn visit(scheduler: &Scheduler) {
    if scheduler.sites.first_visit() {
        scheduler.request(Request::Site);
    }
}

// Instrumented safepoints keep the C++ timing and signpost scopes. The
// caller already has the thread, including when TLS is being torn down.
#[no_mangle]
extern "C" fn Kotlin_Rust_pollScheduler(state: &AtomicI32) {
    if let Some(scheduler) = current() {
        poll(scheduler, state);
    }
}

#[cold]
fn wait_for_assists(owner: &assists::Assists, state: &AtomicI32, epoch: i64) {
    let start = enabled(INFO, &[PAUSE_TAG]).then(|| platform::now_ns());
    state.store(NATIVE, SeqCst);
    log!(DEBUG, [PAUSE_TAG], "Suspending mutation (assisting GC)");
    log!(DEBUG, [GC], "Thread is assisting for epoch %lld", epoch);
    assists::wait(owner, epoch);
    log!(DEBUG, [GC], "Thread has assisted for epoch %lld", epoch);
    // Recheck the suspension request without recursively entering the poll.
    suspension::resume_mutator(state);
    if let Some(start) = start {
        let elapsed = (platform::now_ns() - start) / 1000;
        log!(
            INFO,
            [PAUSE_TAG],
            "Resuming mutation after %llu microseconds of suspension (assisting GC)",
            elapsed
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::pacer::config::config;
    use crate::safepoint::{tests::TEST_LOCK, RUNNABLE};
    use std::thread;

    unsafe extern "C" fn ticket(context: *mut u8) -> i64 {
        (*context.cast::<AtomicI64>()).fetch_add(1, Relaxed) + 1
    }

    fn with_scheduler(config: &Config, run: impl FnOnce(&Scheduler, &AtomicI64)) {
        with_policy(0, config, run);
    }

    fn with_policy(policy: u32, config: &Config, run: impl FnOnce(&Scheduler, &AtomicI64)) {
        let _guard = TEST_LOCK.lock().unwrap();
        let requests = AtomicI64::new(0);
        let background = AtomicI32::new(0);
        unsafe {
            let scheduler = Kotlin_Rust_schedulerCreate(
                policy,
                config,
                &background,
                ptr::from_ref(&requests).cast_mut().cast(),
                None,
                Some(ticket),
            );
            run(&*scheduler, &requests);
            Kotlin_Rust_schedulerDestroy(scheduler);
        }
    }

    const MIB: usize = 1024 * 1024;

    fn default_heap() -> Config {
        let config = config();
        config.target.store((10 * MIB) as i64, Relaxed);
        config.min.store((5 * MIB) as i64, Relaxed);
        config
    }

    #[test]
    fn small_cms_heaps_reuse_only_bounded_capacity_after_allocation_pressure() {
        let config = default_heap();
        with_scheduler(&config, |scheduler, requests| {
            let finish = |live, reserved| {
                let trigger = scheduler.heap.trigger.load(Relaxed);
                allocated_bytes(scheduler, trigger);
                scheduler.finish_sweep(requests.load(Relaxed), live, reserved);
                scheduler.heap.target.load(Relaxed)
            };
            // A manual collection without pressure uses the ordinary target.
            let manual = scheduler.request(Request::Manual);
            scheduler.finish_sweep(manual, 3 * MIB, 9 * MIB);
            assert_eq!(scheduler.heap.target.load(Relaxed), 6 * MIB);
            assert_eq!(finish(3 * MIB, 5 * MIB), 6 * MIB);
            assert_eq!(finish(3 * MIB, 7 * MIB), 7 * MIB);
            assert_eq!(config.target.load(Relaxed), (7 * MIB) as i64);
            let trigger = (7.0 * MIB as f64 * 0.9) as usize;
            assert_eq!(scheduler.heap.trigger.load(Relaxed), trigger);
            allocated_bytes(scheduler, trigger - 1);
            assert_eq!(requests.load(Relaxed), 3);

            for _ in 0..3 {
                assert_eq!(finish(3 * MIB, 16 * MIB), burst_limit(6 * MIB));
            }
            assert_eq!(finish(10 * MIB, 32 * MIB), 20 * MIB);
            assert_eq!(finish(MIB, 16 * MIB), 5 * MIB);
            unsafe { (*scheduler.app_state).store(1, Relaxed) };
            assert_eq!(finish(3 * MIB, 16 * MIB), 6 * MIB);
        });
    }

    #[test]
    fn spare_capacity_never_relaxes_explicit_heap_settings_or_aggressive_pacing() {
        let target = |policy, configure: fn(&Config)| {
            let config = default_heap();
            configure(&config);
            with_policy(policy, &config, |scheduler, _| {
                allocated_bytes(scheduler, scheduler.heap.trigger.load(Relaxed));
                scheduler.finish_sweep(1, 3 * MIB, 16 * MIB);
            });
            config.target.load(Relaxed) as usize
        };
        assert_eq!(target(0, |c| c.auto_tune.store(false, Relaxed)), 10 * MIB);
        assert_eq!(target(0, |c| c.min.store(0, Relaxed)), 6 * MIB);
        assert_eq!(target(0, |c| c.max.store(7 * MIB as i64, Relaxed)), 6 * MIB);
        assert_eq!(target(0, |c| c.max.store(4 * MIB as i64, Relaxed)), 4 * MIB);
        assert_eq!(
            target(0, |c| c.trigger.store(0.8f64.to_bits(), Relaxed)),
            6 * MIB
        );
        assert_eq!(
            target(0, |c| c.utilization.store(0.75f64.to_bits(), Relaxed)),
            5 * MIB
        );
        assert_eq!(target(0, |c| c.assists.store(1, Relaxed)), 6 * MIB);
        assert_eq!(target(0, |c| c.assists.store(2, Relaxed)), 6 * MIB);
        assert_eq!(target(2, |_| {}), 6 * MIB);
    }

    #[test]
    fn cms_starts_at_the_same_trigger_and_bounds_a_burst_across_reports() {
        let config = default_heap();
        with_scheduler(&config, |scheduler, requests| {
            allocated_bytes(scheduler, 9 * MIB - 1);
            assert_eq!(requests.load(Relaxed), 0);
            for bytes in (9 * MIB..11 * MIB).step_by(8192) {
                allocated_bytes(scheduler, bytes);
                assert_eq!(requests.load(Relaxed), 1);
                assert_eq!(assists::pending(&scheduler.assists), 0);
            }
            assert_eq!(config.target.load(Relaxed), (10 * MIB) as i64);
            allocated_bytes(scheduler, 11 * MIB);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            assert_eq!(requests.load(Relaxed), 1);
            scheduler.finish(1, MIB);

            // A smaller heap gets the relative limit, with no carry-over.
            let limit = 5 * MIB + 5 * MIB / 4;
            allocated_bytes(scheduler, limit - 1);
            assert_eq!(requests.load(Relaxed), 2);
            assert_eq!(assists::pending(&scheduler.assists), 0);
            allocated_bytes(scheduler, limit);
            assert_eq!(assists::pending(&scheduler.assists), 2);
            scheduler.finish(2, 10 * MIB);

            // At 20 MiB the original trigger already leaves enough space.
            allocated_bytes(scheduler, 20 * MIB);
            assert_eq!(assists::pending(&scheduler.assists), 3);
            scheduler.finish(3, MIB);
        });
    }

    #[test]
    fn one_large_report_can_request_collection_and_assists_together() {
        assert_eq!(burst_limit(i64::MAX as usize - 1), i64::MAX as usize - 1);
        with_scheduler(&default_heap(), |scheduler, requests| {
            allocated_bytes(scheduler, 13 * MIB);
            assert_eq!(requests.load(Relaxed), 1);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            scheduler.finish(1, MIB);
        });
    }

    #[test]
    fn explicit_assists_take_effect_inside_the_reserve() {
        let config = default_heap();
        with_scheduler(&config, |scheduler, requests| {
            allocated_bytes(scheduler, 10 * MIB);
            assert_eq!(requests.load(Relaxed), 1);
            assert_eq!(assists::pending(&scheduler.assists), 0);
            config.assists.store(1, Relaxed);
            allocated_bytes(scheduler, 10 * MIB + 8192);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            scheduler.finish(1, MIB);
            config.assists.store(2, Relaxed);
            allocated_bytes(scheduler, usize::MAX);
            assert_eq!(requests.load(Relaxed), 2);
            assert_eq!(assists::pending(&scheduler.assists), 0);
            scheduler.finish(2, MIB);
        });
    }

    #[test]
    fn overflow_uses_the_published_target_and_one_assist_override() {
        let config = default_heap();
        with_scheduler(&config, |scheduler, _| {
            // Model a published pacer with a stale copy in the tuning API.
            config.target.store((5 * MIB) as i64, Relaxed);
            assert!(!scheduler.should_assist(10 * MIB));
            assert!(scheduler.should_assist(11 * MIB));
            config.assists.store(2, Relaxed);
            assert!(!config.assists_enabled_if(|| unreachable!()));
            assert!(!scheduler.should_assist(11 * MIB));
            config.assists.store(1, Relaxed);
            assert!(config.assists_enabled_if(|| unreachable!()));
            assert!(scheduler.should_assist(10 * MIB));
        });
    }

    #[test]
    fn custom_heap_settings_and_aggressive_policy_keep_the_strict_limit() {
        let config = default_heap();
        with_scheduler(&config, |scheduler, _| {
            let target = 10 * MIB;
            config.trigger.store(0.8f64.to_bits(), Relaxed);
            assert!(scheduler.should_assist(target));
            config.trigger.store(0.9f64.to_bits(), Relaxed);
            config.utilization.store(0.6f64.to_bits(), Relaxed);
            assert!(scheduler.should_assist(target));
            config.utilization.store(0.5f64.to_bits(), Relaxed);
            config.min.store(0, Relaxed);
            assert!(scheduler.should_assist(target));
        });
        with_policy(2, &default_heap(), |scheduler, _| {
            allocated_bytes(scheduler, 10 * MIB);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            scheduler.finish(1, MIB);
        });
    }

    #[test]
    fn manual_never_retunes_activates_or_schedules_automatically() {
        let config = config();
        with_policy(1, &config, |scheduler, requests| {
            assert!(scheduler.next_timeout().is_none());
            allocated_bytes(scheduler, usize::MAX);
            poll(scheduler, &AtomicI32::new(RUNNABLE));
            assert_eq!(requests.load(Relaxed), 0);
            assert_eq!(scheduler.request(Request::Manual), 1);
            scheduler.finish(1, 200);
            assert_eq!(config.target.load(Relaxed), 100);
            assert_eq!(scheduler.request(Request::Manual), 2);
        });
    }

    #[test]
    fn aggressive_sites_still_trigger_during_collection_but_no_timer_runs() {
        with_policy(2, &config(), |scheduler, requests| {
            assert!(scheduler.next_timeout().is_none());
            assert!(crate::safepoint::Kotlin_Rust_safePointsActive());
            assert_eq!(scheduler.request(Request::Manual), 1);
            visit(scheduler);
            assert_eq!(requests.load(Relaxed), 2);
            allocated_bytes(scheduler, 100);
            assert_eq!(assists::pending(&scheduler.assists), 2);
            scheduler.finish(1, 50);
            scheduler.finish(2, 50);
            assert_eq!(assists::pending(&scheduler.assists), 0);
        });
    }

    #[test]
    fn retuning_invalidates_stale_pressure_and_preserves_a_manual_request() {
        let config = config();
        config.max.store(500, Relaxed);
        with_scheduler(&config, |scheduler, requests| {
            let old = scheduler.heap.state.load(Acquire) & !UPDATING;
            allocated_bytes(scheduler, 89);
            assert_eq!(requests.load(Relaxed), 0);
            allocated_bytes(scheduler, 90);
            assert_eq!(scheduler.heap.trigger.load(Relaxed), 100);
            allocated_bytes(scheduler, 100);
            // A capped target suppresses default assists, but the explicit
            // setting must be picked up before the next collection.
            assert_eq!(assists::pending(&scheduler.assists), 0);
            config.assists.store(1, Relaxed);
            allocated_bytes(scheduler, 101);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            assert_eq!(scheduler.heap.trigger.load(Relaxed), usize::MAX);

            assert_eq!(scheduler.request(Request::Manual), 2);
            scheduler.finish(1, 80);
            assert_eq!(config.target.load(Relaxed), 160);
            assert_eq!(
                scheduler.request(Request::Allocation {
                    bytes: 200,
                    generation: old
                }),
                0
            );
            assert_eq!(scheduler.heap.trigger.load(Relaxed), 144);
            allocated_bytes(scheduler, 160);
            assert_eq!(requests.load(Relaxed), 2);
            assert_eq!(assists::pending(&scheduler.assists), 2);
            config.auto_tune.store(false, Relaxed);
            config.trigger.store(0.5f64.to_bits(), Relaxed);
            scheduler.finish(2, 20);
            assert_eq!(scheduler.heap.trigger.load(Relaxed), 80);
        });
    }

    #[test]
    fn explicit_collections_wait_in_native_and_restore_the_caller() {
        with_scheduler(&config(), |scheduler, requests| {
            for initial in [RUNNABLE, NATIVE] {
                let state = AtomicI32::new(initial);
                let expected = requests.load(Relaxed) + 1;
                let mut waited = 0;
                unsafe {
                    collect(scheduler, &state, |epoch| {
                        assert_eq!(state.load(SeqCst), NATIVE);
                        waited = epoch;
                    });
                }
                assert_eq!(waited, expected);
                assert_eq!(state.load(SeqCst), initial);
            }
        });
    }

    #[test]
    fn assisted_mutator_stays_native_through_a_second_suspension() {
        with_scheduler(&config(), |scheduler, _| {
            allocated_bytes(scheduler, 100);
            assert_eq!(assists::pending(&scheduler.assists), 1);
            let state = AtomicI32::new(RUNNABLE);
            thread::scope(|scope| {
                let mutator = scope.spawn(|| crate::pacer::poll(scheduler, &state));
                suspension::wait_for_mutator(&state);
                assert!(suspension::try_request(c"Memory dump"));
                scheduler.finish(1, 10);
                assert_eq!(state.load(SeqCst), NATIVE);
                assert!(!mutator.is_finished());
                unsafe { suspension::resume_threads() };
                mutator.join().unwrap();
            });
            assert_eq!(state.load(SeqCst), RUNNABLE);
        });
    }
}
