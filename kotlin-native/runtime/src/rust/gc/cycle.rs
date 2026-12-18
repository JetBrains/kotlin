/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One collector consumes a coalesced stream of requests. The first pause
//! commits the snapshot boundary, so requests after it need another epoch
//! even when the previous sweep or finalizers have not finished.

use super::{
    concurrent,
    roots::{self, ThreadRoots},
    stats::{self, Pause, Stage},
};
use crate::external;
use crate::heap::{self, finalizers, sweep};
use crate::logging::{log, GC, INFO};
use crate::runtime::yield_thread;
use crate::safepoint::suspension;
use crate::sync::{Condvar, Mutex, Thread};
use core::cell::UnsafeCell;
use core::ffi::CStr;
use core::mem::MaybeUninit;
use core::sync::atomic::{AtomicBool, AtomicI32, AtomicI64, AtomicPtr, AtomicUsize, Ordering::*};

const SHUTDOWN: i64 = -1;

// Only GlobalData registers its collector. A mutator can schedule as soon
// as GlobalData becomes visible, even before the worker starts running.
static GLOBAL: AtomicPtr<Collector> = AtomicPtr::new(core::ptr::null_mut());

#[no_mangle]
extern "C" fn Kotlin_rust_gc_register(gc: *mut Collector) {
    GLOBAL.store(gc, Release);
}

fn global() -> &'static Collector {
    // GlobalData is never destroyed. Local collectors do not publish here.
    unsafe { GLOBAL.load(Acquire).as_ref().unwrap_or_else(|| abort()) }
}

pub(crate) fn schedule() -> i64 {
    Kotlin_rust_gc_schedule(global())
}

#[cfg(not(test))]
pub(crate) fn wait_finalizers(epoch: i64) {
    Kotlin_rust_gc_waitFinalized(global(), epoch);
}

#[cfg(not(test))]
pub(crate) fn finalizers_done(epoch: i64) {
    Kotlin_rust_gc_finalized(global(), epoch);
}

// A request belongs to the single collector. Completion has independent
// waiters for sweep and finalization. Most automatic cycles have neither.
struct Event {
    value: AtomicI64,
    sleepers: AtomicUsize,
    mutex: Mutex,
    changed: Condvar,
}

struct Collector {
    requests: Event,
    finished: Event,
    finalized: Event,
    allocator: *mut u8,
    // Only the creator and the joining thread access the handle.
    worker: UnsafeCell<MaybeUninit<Thread>>,
}

// RustGCContext in GCImpl.cpp. All pointers refer to process-lifetime
// storage. Only the worker reads this descriptor, on its own stack.
#[repr(C)]
struct Runtime {
    heap: *const heap::Heap,
    finalizers: *const finalizers::Finalizers,
    globals: *const AtomicPtr<roots::Block>,
    head: *mut u8,
    tail: *mut u8,
    storage: *const external::Chain,
    consumer: *const AtomicBool,
    dispose_on_main: bool,
}

const _: () = {
    assert!(size_of::<Runtime>() == 64);
    assert!(core::mem::offset_of!(Runtime, dispose_on_main) == 56);
};

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
    fn Kotlin_rust_gc_waitInitialized(allocator: *mut u8, context: *mut u8);
}

impl Event {
    // The owner initializes each event once, in its final location.
    unsafe fn new() -> Self {
        Self {
            value: AtomicI64::new(0),
            sleepers: AtomicUsize::new(0),
            mutex: Mutex::new(),
            changed: Condvar::new(),
        }
    }

    unsafe fn init(&self) {
        self.mutex.init();
        self.changed.init();
    }

    unsafe fn destroy(&self) {
        self.changed.destroy();
        self.mutex.destroy();
    }

    fn wait(&self, minimum: i64, mut timeout: impl FnMut() -> Option<u64>) -> i64 {
        loop {
            let value = self.value.load(Acquire);
            if value >= minimum || value == SHUTDOWN {
                return value;
            }
            // The timer may itself request a collection. Never call it while
            // holding the request lock. A spurious wake recomputes the delay.
            let delay = timeout();
            if delay == Some(0) {
                continue;
            }

            let guard = self.mutex.lock();
            self.sleepers.fetch_add(1, SeqCst);
            let value = self.value.load(SeqCst);
            if value < minimum && value != SHUTDOWN {
                match delay {
                    Some(micros) => {
                        self.changed.wait_timeout_us(&guard, micros);
                    }
                    None => self.changed.wait(&guard),
                }
            }
            self.sleepers.fetch_sub(1, SeqCst);
        }
    }

    fn notify(&self, all: bool) {
        // With the SC publication and recheck, either we see registration
        // or the waiter sees the new value. Taking the lock then closes
        // the interval between a waiter's recheck and entering pthreads.
        if self.sleepers.load(SeqCst) != 0 {
            let _guard = self.mutex.lock();
            if all {
                self.changed.notify_all();
            } else {
                self.changed.notify_one();
            }
        }
    }

    fn advance(&self, epoch: i64) {
        if self
            .value
            .fetch_update(SeqCst, Relaxed, |old| {
                (old != SHUTDOWN && old < epoch).then_some(epoch)
            })
            .is_ok()
        {
            self.notify(true);
        }
    }

    fn shutdown(&self) {
        self.value.store(SHUTDOWN, SeqCst);
        self.notify(true);
    }
}

// Encode the last started epoch in the high bits and the presence of a
// request in the low bit. A single atomic RMW orders requests against the
// snapshot boundary. No mutex or broadcast is needed in the first pause.
fn request(state: &AtomicI64) -> (i64, bool) {
    let old = state.fetch_or(1, SeqCst);
    ((old >> 1) + 1, old & 1 == 0)
}

fn start(state: &AtomicI64, epoch: i64) {
    // Preserve shutdown even if it races a collection already in flight.
    let _ = state.compare_exchange(epoch * 2 - 1, epoch * 2, AcqRel, Relaxed);
}

unsafe extern "C" fn run(context: *mut u8) {
    let gc = &*context.cast::<Collector>();
    let mut runtime = MaybeUninit::<Runtime>::uninit();
    Kotlin_rust_gc_waitInitialized(gc.allocator, runtime.as_mut_ptr().cast());
    let runtime = runtime.assume_init();
    if concurrent::concurrent() {
        log!(INFO, [GC], "Initializing Rust concurrent GC.");
    } else {
        log!(INFO, [GC], "Initializing Rust stop-the-world GC.");
    }
    let scheduler = if core::ptr::eq(GLOBAL.load(Acquire), gc) {
        crate::pacer::current()
    } else {
        None
    };
    let mut next = 1;
    loop {
        let request = gc.requests.wait(next, || {
            scheduler.and_then(crate::pacer::Scheduler::next_timeout)
        });
        if request == SHUTDOWN {
            return;
        }
        let epoch = (request >> 1) + 1;
        collect(gc, &runtime, scheduler, epoch);
        next = epoch * 2 + 1;
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_create(allocator: *mut u8) -> *mut Collector {
    let gc = malloc(size_of::<Collector>()).cast::<Collector>();
    if gc.is_null() {
        abort();
    }
    gc.write(Collector {
        requests: Event::new(),
        finished: Event::new(),
        finalized: Event::new(),
        allocator,
        worker: UnsafeCell::new(MaybeUninit::uninit()),
    });
    (*gc).requests.init();
    (*gc).finished.init();
    (*gc).finalized.init();
    let worker = Thread::spawn(c"Main GC thread", run, gc.cast());
    (*(*gc).worker.get()).write(worker);
    gc
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_schedule(gc: &Collector) -> i64 {
    let (epoch, notify) = request(&gc.requests.value);
    if notify {
        // A runnable mutator may briefly take the event lock to wake
        // the worker. The worker releases that lock before collecting.
        crate::platform::without_checks(|| gc.requests.notify(false));
    }
    epoch
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_waitFinished(gc: &Collector, epoch: i64) {
    gc.finished.wait(epoch, || None);
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_waitFinalized(gc: &Collector, epoch: i64) {
    // A cleaner or ObjC destructor on the regular worker can request
    // another cycle. Its own batch must return before even an empty later
    // job can complete. Sweep still runs on the independent collector.
    if crate::runtime::is_finalizer_thread() {
        Kotlin_rust_gc_waitFinished(gc, epoch);
    } else {
        gc.finalized.wait(epoch, || None);
    }
}

#[no_mangle]
extern "C" fn Kotlin_rust_gc_finalized(gc: &Collector, epoch: i64) {
    stats::finalizers_done(epoch);
    gc.finalized.advance(epoch);
}

// GlobalData normally lives until process exit. Explicit destruction
// requires exclusive access from clients, just like joining a utility thread.
#[no_mangle]
unsafe extern "C" fn Kotlin_rust_gc_destroy(gc: *mut Collector) {
    (*gc).requests.shutdown();
    (*gc).finished.shutdown();
    (*gc).finalized.shutdown();
    (*(*gc).worker.get()).assume_init_read().join();
    (*gc).requests.destroy();
    (*gc).finished.destroy();
    (*gc).finalized.destroy();
    free(gc.cast());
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

// Native releases can proceed during the rest of the root scan.
pub(super) fn stable_roots_scanned() {
    if concurrent::concurrent() {
        EXTERNAL.end_scan();
    }
}

unsafe fn request_suspension(epoch: i64, pause: Pause, reason: &'static CStr) {
    suspension::request_from_native(reason);
    pause.requested(epoch);
}

pub(super) unsafe fn suspend_for_marking(epoch: i64, reason: &'static CStr) {
    request_suspension(epoch, Pause::Second, reason);
    // The collector has no ThreadData and never exempts a mutator.
    roots::wait_for_threads(core::ptr::null_mut());
    Pause::Second.suspended(epoch);
}

unsafe fn resume(epoch: i64, pause: Pause) {
    suspension::resume_threads();
    pause.resumed(epoch);
}

unsafe fn collect(
    gc: &Collector,
    runtime: &Runtime,
    scheduler: Option<&crate::pacer::Scheduler>,
    epoch: i64,
) {
    // A memory dump uses the same guard. Hold it until the detached pages
    // are swept and the finalizer queues are owned by the scheduler.
    let _guard = super::lock::acquire();
    let heap = &*runtime.heap;
    stats::create(epoch, heap::reserved_bytes(heap));
    let concurrent = concurrent::concurrent();
    let mut snapshot = ThreadRoots::new();
    // Reset the collector's deadline while mutators are running. Commit the
    // epoch only after suspension so earlier requests still coalesce.
    if let Some(scheduler) = scheduler {
        scheduler.restart();
    }
    request_suspension(epoch, Pause::First, c"GC stop the world: mark");
    roots::wait_and_capture(&mut snapshot, epoch, &*runtime.storage, || {
        Pause::First.suspended(epoch);
        start(&gc.requests.value, epoch);
    });

    if concurrent {
        // Native threads cannot see safepoints. Exclude final releases
        // until stable_roots_scanned, before scanning ordinary globals.
        EXTERNAL.begin_scan();
        concurrent::begin();
        resume(epoch, Pause::First);
    }

    let head = snapshot.enqueue();
    let stage = Stage::start();
    let (head, global, stable) =
        roots::scan_globals(head, &*runtime.globals, runtime.head, runtime.tail);
    stats::roots(
        epoch,
        snapshot.counts.tls,
        snapshot.counts.stack,
        global,
        stable,
    );
    stage.roots(epoch, global, stable);

    // Marking can already have requested the second pause when producers
    // are still busy at the retry limit or weak processing is synchronous.
    let stage = Stage::start();
    let mark = concurrent::mark(epoch, head);
    if !mark.closed {
        // It is never safe to sweep with a producer still publishing work.
        abort();
    }
    stats::marked(epoch, mark.marked);
    stage.mark(epoch, mark.marked);
    let stage = Stage::start();
    let weak = external::process_weaks(&*runtime.storage, &*runtime.consumer);
    stage.weaks(epoch, weak.undisposed, weak.alive, weak.nulled);
    if !mark.suspended {
        request_suspension(epoch, Pause::Second, c"GC stop the world: prepare to sweep");
    }

    // Keep the registry pinned through cache reset. Otherwise a detaching
    // thread can run its entire destructor between the two traversals.
    roots::reset_mutators(!mark.suspended, || {
        if !mark.suspended {
            Pause::Second.suspended(epoch);
        }
        if concurrent {
            concurrent::end();
        }
    });
    heap::prepare(heap);
    if concurrent {
        resume(epoch, Pause::Second);
    }
    let stage = Stage::start();
    let objects = sweep::sweep_heap(heap, runtime.dispose_on_main);
    stats::swept(
        epoch,
        false,
        objects.kept,
        objects.bytes,
        objects.swept,
        objects.extra_marks,
    );
    stage.sweep(epoch, false, objects.kept, objects.bytes, objects.swept);
    let stage = Stage::start();
    let extra = sweep::sweep_extra(heap);
    stats::swept(epoch, true, extra.kept, extra.bytes, extra.swept, 0);
    stage.sweep(epoch, true, extra.kept, extra.bytes, extra.swept);
    // Pacing is based on live bytes. The reservation also bounds how much
    // capacity a small adaptive heap can reuse before the next trigger.
    let live = objects.bytes + extra.bytes;
    if let Some(scheduler) = scheduler {
        scheduler.finish_sweep(epoch, live, heap::reserved_bytes(heap));
    }
    if !concurrent {
        resume(epoch, Pause::First);
    }
    stats::finish(epoch, heap::reserved_bytes(heap));
    gc.finished.advance(epoch);
    let queues = objects.into_queues();
    stats::finalizers_scheduled(epoch, queues.count());
    finalizers::schedule(&*runtime.finalizers, queues, epoch, |done| {
        Kotlin_rust_gc_finalized(gc, done);
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{sync::Barrier, thread};

    #[test]
    fn a_timer_can_request_work_from_the_waiting_collector() {
        unsafe {
            let requests = Event::new();
            requests.init();
            let mut first = true;
            let value = requests.wait(1, || {
                if core::mem::take(&mut first) {
                    return Some(100);
                }
                assert_eq!(request(&requests.value), (1, true));
                requests.notify(false);
                Some(0)
            });
            assert_eq!(value, 1);
            assert_eq!(requests.sleepers.load(Relaxed), 0);
            requests.destroy();
        }
    }

    #[test]
    fn completion_and_shutdown_wake_waiters_at_different_epochs() {
        unsafe {
            let finished = Event::new();
            finished.init();
            thread::scope(|scope| {
                let callers: [_; 8] = core::array::from_fn(|i| {
                    let event = &finished;
                    scope.spawn(move || event.wait(1 + i as i64 % 2, || None))
                });
                while finished.sleepers.load(SeqCst) != callers.len() {
                    thread::yield_now();
                }
                finished.advance(1);
                for (i, caller) in callers.into_iter().enumerate() {
                    if i % 2 == 0 {
                        assert_eq!(caller.join().unwrap(), 1);
                    }
                }
                finished.shutdown();
            });
            assert_eq!(finished.sleepers.load(Relaxed), 0);
            assert_eq!(finished.wait(2, || unreachable!()), SHUTDOWN);
            finished.destroy();
        }
    }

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
