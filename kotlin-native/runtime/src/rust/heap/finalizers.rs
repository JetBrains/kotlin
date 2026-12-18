/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Transfer sweep results without walking the finalizer lists again. The
//! dedicated worker completes regular epochs in order and can coalesce a
//! backlog. Objects destined for the main thread are dispatched separately:
//! waiting for them here would deadlock an explicit GC on the main thread.

use super::sweep;
use crate::sync::{Condvar, Mutex, Thread};
use crate::KRef;
use core::cell::UnsafeCell;
use core::mem;
use core::ptr;

#[cfg(not(test))]
extern "C" {
    fn Kotlin_initRuntimeIfNeeded();
    fn Kotlin_system_getSteadyTimeNanos() -> i64;
    fn Kotlin_RustFinalizers_EpochDone(epoch: i64);
    fn Kotlin_RustFinalizers_Batch(queue: *mut Queue, limit: u64, main: bool);
    fn Kotlin_RustFinalizers_RunLoop(platform: KRef);
    fn Kotlin_RustFinalizers_Signal(platform: KRef, main: bool);
}

// Every queue has a single owner: the sweeper, the scheduler under its
// mutex, or a worker draining a detached batch outside the mutex.
#[derive(Default)]
#[repr(C)]
pub(super) struct Queue {
    pub(super) head: KRef,
    tail: KRef,
    count: u64,
}

impl Queue {
    #[inline]
    pub(super) unsafe fn push(&mut self, cell: KRef) {
        if self.head.is_null() {
            self.tail = cell;
        }
        cell.cast::<KRef>().write(self.head);
        self.head = cell;
        self.count += 1;
    }

    unsafe fn append(&mut self, other: Self) {
        if other.head.is_null() {
            return;
        }
        if self.head.is_null() {
            *self = other;
        } else {
            self.tail.cast::<KRef>().write(other.head);
            self.tail = other.tail;
            self.count += other.count;
        }
    }

    unsafe fn pop(&mut self) -> Option<KRef> {
        let cell = self.head;
        if cell.is_null() {
            return None;
        }
        self.head = cell.cast::<KRef>().read();
        self.count -= 1;
        if self.head.is_null() {
            self.tail = ptr::null_mut();
        }
        Some(cell)
    }
}

#[derive(Default)]
pub(super) struct Queues {
    pub(super) regular: Queue,
    pub(super) main: Queue,
}

#[derive(Default)]
struct Job {
    queue: Queue,
    epoch: i64,
}

#[derive(Default)]
struct State {
    thread: Option<Thread>,
    ready: bool,
    worker_busy: bool,
    stopping: bool,
    exiting: bool,
    job: Option<Job>,
    main: Queue,
    main_busy: bool,
    last_main: Option<i64>,
}

impl State {
    fn running(&self) -> bool {
        self.thread.is_some() || self.stopping
    }

    // Always consume the older queue first. Do not report the last epoch
    // until the regular worker has completed all earlier jobs.
    unsafe fn enqueue(
        &mut self,
        mut queues: Queues,
        epoch: i64,
        main_available: bool,
    ) -> (bool, bool) {
        if !main_available {
            queues.regular.append(mem::take(&mut queues.main));
        }
        let signal_main =
            self.main.head.is_null() && !queues.main.head.is_null() && !self.main_busy;
        self.main.append(queues.main);
        // The collector is the only submitter. An idle worker (including an
        // already started one) need not wake just to acknowledge an empty
        // epoch. A detached batch stays busy through its completion callback.
        let immediate = queues.regular.head.is_null() && self.job.is_none() && !self.worker_busy;
        if !immediate {
            let job = self.job.get_or_insert_with(Job::default);
            job.queue.append(queues.regular);
            job.epoch = epoch;
        }
        (immediate, signal_main)
    }
}

pub(super) struct Finalizers {
    // Owned by the sole GC thread between object sweep and epoch completion.
    pending: UnsafeCell<Queues>,
    mutex: Mutex,
    wake: Condvar,
    state: UnsafeCell<State>,
    platform: KRef,
    run_loop: bool,
}

impl Finalizers {
    pub(super) unsafe fn submit(&self, queues: Queues) -> u64 {
        let count = queues.regular.count + queues.main.count;
        *self.pending.get() = queues;
        count
    }

    // Call while locked. The worker installs its run loop before publishing
    // readiness. A job submitted earlier is picked up on initialization.
    unsafe fn signal(&self, state: &State) {
        if !state.ready || state.worker_busy {
            return;
        }
        if self.run_loop {
            Kotlin_RustFinalizers_Signal(self.platform, false);
        } else {
            self.wake.notify_all();
        }
    }

    unsafe fn start(&self, state: &mut State) {
        if !state.running() {
            let arg = ptr::from_ref(self).cast_mut().cast();
            // Linux and Android allow 15 bytes plus a terminating NUL.
            let name = if cfg!(target_vendor = "apple") {
                c"GC finalizer processor"
            } else {
                c"GC finalizer"
            };
            state.thread = Some(Thread::spawn(name, worker, arg));
        }
    }

    unsafe fn ready(&self) {
        let _guard = self.mutex.lock();
        let state = &mut *self.state.get();
        state.ready = true;
        self.wake.notify_all();
        if self.run_loop && (state.job.is_some() || state.stopping) {
            self.signal(state);
        }
    }

    // Native waiting and GC callbacks must never hold the scheduler lock
    // while transitioning to runnable state or running Kotlin code.
    unsafe fn work(&self) -> bool {
        let job = {
            let guard = self.mutex.lock();
            loop {
                let state = &mut *self.state.get();
                // An Objective-C destructor can spin a nested run loop.
                // Never let a younger epoch complete inside its predecessor.
                if state.worker_busy {
                    return true;
                }
                if let Some(job) = state.job.take() {
                    state.worker_busy = true;
                    break job;
                }
                if state.stopping {
                    state.ready = false;
                    state.exiting = true;
                    return false;
                }
                if self.run_loop {
                    return true;
                }
                self.wake.wait(&guard);
            }
        };
        let mut queue = job.queue;
        if !queue.head.is_null() {
            Kotlin_RustFinalizers_Batch(&mut queue, u64::MAX, false);
        }
        Kotlin_RustFinalizers_EpochDone(job.epoch);
        let _guard = self.mutex.lock();
        let state = &mut *self.state.get();
        state.worker_busy = false;
        if state.job.is_some() {
            // The plain pthread loops back to work immediately. The run loop
            // needs a new source notification even if one arrived mid-batch.
            if self.run_loop {
                self.signal(state);
            }
        } else if state.stopping {
            state.ready = false;
            state.exiting = true;
            return false;
        }
        true
    }

    unsafe fn stop(&self) {
        let thread = {
            let guard = self.mutex.lock();
            while (*self.state.get()).stopping {
                self.wake.wait(&guard);
            }
            let state = &mut *self.state.get();
            let Some(thread) = state.thread.take() else {
                return;
            };
            state.stopping = true;
            self.signal(state);
            thread
        };
        thread.join();
        let _guard = self.mutex.lock();
        let state = &mut *self.state.get();
        state.stopping = false;
        state.exiting = false;
        self.wake.notify_all();
    }
}

unsafe extern "C" fn worker(arg: KRef) {
    let owner = &*arg.cast::<Finalizers>();
    Kotlin_initRuntimeIfNeeded();
    if owner.run_loop {
        Kotlin_RustFinalizers_RunLoop(owner.platform);
    } else {
        owner.ready();
        while owner.work() {}
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Create(
    platform: KRef,
    run_loop: bool,
) -> *mut Finalizers {
    let result = super::zeroed(mem::size_of::<Finalizers>()).cast::<Finalizers>();
    result.write(Finalizers {
        pending: UnsafeCell::new(Queues::default()),
        mutex: Mutex::new(),
        wake: Condvar::new(),
        state: UnsafeCell::new(State::default()),
        platform,
        run_loop,
    });
    (*result).mutex.init();
    (*result).wake.init();
    result
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Destroy(ctx: *mut Finalizers) {
    (*ctx).stop();
    (*ctx).wake.destroy();
    (*ctx).mutex.destroy();
    ptr::drop_in_place(ctx);
    super::free(ctx.cast());
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Start(owner: &Finalizers) {
    let guard = owner.mutex.lock();
    loop {
        let state = &mut *owner.state.get();
        if !state.stopping {
            owner.start(state);
            if state.ready {
                return;
            }
        }
        owner.wake.wait(&guard);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Stop(owner: &Finalizers) {
    owner.stop();
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Clear(owner: &Finalizers) {
    // Test teardown has joined the regular thread and no main task is active.
    let _guard = owner.mutex.lock();
    *owner.pending.get() = Queues::default();
    *owner.state.get() = State::default();
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Running(owner: &Finalizers) -> bool {
    let _guard = owner.mutex.lock();
    (*owner.state.get()).running()
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Schedule(
    owner: &Finalizers,
    epoch: i64,
    main_available: bool,
) {
    let queues = mem::take(&mut *owner.pending.get());
    let (immediate, signal_main) = {
        let guard = owner.mutex.lock();
        // Keep accepting work until the worker has drained its last job.
        // Once it commits to exiting, wait for the join before restarting.
        while (*owner.state.get()).exiting {
            owner.wake.wait(&guard);
        }
        let state = &mut *owner.state.get();
        let wake = state.job.is_none();
        let actions = state.enqueue(queues, epoch, main_available);
        if state.job.is_some() {
            owner.start(state);
            if wake {
                owner.signal(state);
            }
        }
        actions
    };
    if immediate {
        Kotlin_RustFinalizers_EpochDone(epoch);
    }
    if signal_main {
        Kotlin_RustFinalizers_Signal(owner.platform, true);
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Ready(owner: &Finalizers) {
    owner.ready();
}

#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Work(owner: &Finalizers) -> bool {
    owner.work()
}

// Called inside the platform's autorelease pool and Kotlin state guard.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Drain(queue: &mut Queue, limit: u64, main: bool) {
    for index in 0..limit {
        let Some(cell) = queue.pop() else { break };
        sweep::finalize(cell);
        // Long regular queues also need bounded opportunities for suspension.
        if main || index & 63 == 63 {
            #[cfg(not(test))]
            crate::safepoint::Kotlin_Rust_poll(ptr::null_mut(), false);
        }
    }
}

// Return -1 when idle, otherwise the delay until another run loop task.
// The run loop can re-enter while disposing an Objective-C object, so only
// one invocation owns the local queue at a time.
#[no_mangle]
unsafe extern "C" fn Kotlin_RustFinalizers_Main(
    owner: &Finalizers,
    budget: i64,
    cooldown: i64,
    batch: u64,
) -> i64 {
    let start = Kotlin_system_getSteadyTimeNanos();
    let deadline = start.saturating_add(budget.max(0));
    let mut queue = {
        let _guard = owner.mutex.lock();
        let state = &mut *owner.state.get();
        if state.main_busy || state.main.head.is_null() {
            return -1;
        }
        if let Some(last) = state.last_main {
            let until = last.saturating_add(cooldown);
            if start < until {
                return until.saturating_sub(start);
            }
        }
        state.main_busy = true;
        mem::take(&mut state.main)
    };
    loop {
        Kotlin_RustFinalizers_Batch(&mut queue, batch.max(1), true);
        let now = Kotlin_system_getSteadyTimeNanos();
        if !queue.head.is_null() && now < deadline {
            continue;
        }
        let _guard = owner.mutex.lock();
        let state = &mut *owner.state.get();
        queue.append(mem::take(&mut state.main));
        if queue.head.is_null() || now >= deadline {
            state.last_main = Some(now);
            state.main_busy = false;
            state.main = queue;
            return if state.main.head.is_null() {
                -1
            } else {
                cooldown.max(0)
            };
        }
    }
}

#[cfg(test)]
use tests::*;

#[cfg(test)]
#[allow(non_snake_case)]
mod tests {
    use super::*;
    use core::sync::atomic::{AtomicI64, Ordering::*};

    static EPOCH_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());
    static EPOCH: AtomicI64 = AtomicI64::new(-1);
    static NOW: AtomicI64 = AtomicI64::new(0);

    pub(super) unsafe fn Kotlin_initRuntimeIfNeeded() {}
    pub(super) unsafe fn Kotlin_RustFinalizers_EpochDone(epoch: i64) {
        EPOCH.store(epoch, Release);
    }
    pub(super) unsafe fn Kotlin_RustFinalizers_RunLoop(_: KRef) {
        unreachable!();
    }
    pub(super) unsafe fn Kotlin_RustFinalizers_Signal(_: KRef, _: bool) {}
    pub(super) unsafe fn Kotlin_system_getSteadyTimeNanos() -> i64 {
        NOW.load(Relaxed)
    }
    pub(super) unsafe fn Kotlin_RustFinalizers_Batch(queue: *mut Queue, limit: u64, main: bool) {
        Kotlin_RustFinalizers_Drain(&mut *queue, limit, main);
        if main {
            NOW.fetch_add(10, Relaxed);
        }
    }

    // One link word followed by the four-word test ExtraObjectData.
    type Cell = [usize; 5];

    #[test]
    fn empty_epochs_only_bypass_an_idle_worker() {
        let _lock = EPOCH_LOCK.lock().unwrap();
        unsafe {
            let ptr = Kotlin_RustFinalizers_Create(ptr::null_mut(), false);
            let owner = &*ptr;
            Kotlin_RustFinalizers_Start(owner);
            let guard = owner.mutex.lock();
            let state = &mut *owner.state.get();
            assert!(state.enqueue(Queues::default(), 17, false).0);
            assert!(state.job.is_none() && !state.worker_busy);
            state.worker_busy = true;
            assert!(!state.enqueue(Queues::default(), 18, false).0);
            state.worker_busy = false;
            assert!(!state.enqueue(Queues::default(), 19, false).0);
            assert_eq!(state.job.as_ref().unwrap().epoch, 19);
            drop(guard);
            Kotlin_RustFinalizers_Destroy(ptr);
            assert_eq!(EPOCH.load(Acquire), 19);
        }
    }

    #[test]
    fn stop_drains_all_regular_epochs_and_main_fallback_before_joining() {
        let _lock = EPOCH_LOCK.lock().unwrap();
        unsafe {
            let ptr = Kotlin_RustFinalizers_Create(ptr::null_mut(), false);
            let owner = &*ptr;
            Kotlin_RustFinalizers_Schedule(owner, 0, false);
            assert_eq!(EPOCH.load(Acquire), 0);
            assert!(!Kotlin_RustFinalizers_Running(owner));

            let mut cells = [Cell::default(); 256];
            for (index, cell) in cells.iter_mut().enumerate() {
                let mut queues = Queues::default();
                let queue = if index % 2 == 0 {
                    &mut queues.main
                } else {
                    &mut queues.regular
                };
                queue.push(cell.as_mut_ptr().cast());
                assert_eq!(owner.submit(queues), 1);
                Kotlin_RustFinalizers_Schedule(owner, index as i64 + 1, false);
            }
            Kotlin_RustFinalizers_Stop(owner);
            assert_eq!(EPOCH.load(Acquire), 256);
            assert!(cells.iter().all(|cell| cell[2] != 0));
            Kotlin_RustFinalizers_Start(owner);
            assert!(Kotlin_RustFinalizers_Running(owner));
            Kotlin_RustFinalizers_Schedule(owner, 257, false);
            Kotlin_RustFinalizers_Stop(owner);
            assert_eq!(EPOCH.load(Acquire), 257);
            Kotlin_RustFinalizers_Destroy(ptr);
        }
    }

    #[test]
    fn run_loop_defers_nested_work_and_honors_a_coalesced_stop_after_the_last_job() {
        let _lock = EPOCH_LOCK.lock().unwrap();
        unsafe {
            let ptr = Kotlin_RustFinalizers_Create(ptr::null_mut(), true);
            let owner = &*ptr;
            let state = &mut *owner.state.get();
            state.ready = true;
            state.stopping = true;
            state.worker_busy = true;
            state.job = Some(Job {
                queue: Queue::default(),
                epoch: 42,
            });
            assert!(Kotlin_RustFinalizers_Work(owner));
            assert!((*owner.state.get()).job.is_some());
            (*owner.state.get()).worker_busy = false;
            assert!(!Kotlin_RustFinalizers_Work(owner));
            assert_eq!(EPOCH.load(Acquire), 42);
            assert!((*owner.state.get()).exiting);
            Kotlin_RustFinalizers_Clear(owner);
            Kotlin_RustFinalizers_Destroy(ptr);
        }
    }

    #[test]
    fn main_thread_batches_keep_order_and_observe_the_cooldown_without_a_worker() {
        unsafe {
            let ptr = Kotlin_RustFinalizers_Create(ptr::null_mut(), false);
            let owner = &*ptr;
            let mut cells = [Cell::default(); 3];
            for (index, cell) in cells.iter_mut().enumerate() {
                let mut queues = Queues::default();
                queues.main.push(cell.as_mut_ptr().cast());
                let (immediate, signal) = (*owner.state.get()).enqueue(queues, index as i64, true);
                assert!(immediate);
                assert_eq!(signal, index == 0);
            }
            (*owner.state.get()).main_busy = true;
            assert_eq!(Kotlin_RustFinalizers_Main(owner, 10, 5, 1), -1);
            (*owner.state.get()).main_busy = false;
            assert_eq!(Kotlin_RustFinalizers_Main(owner, 10, 5, 1), 5);
            assert_ne!(cells[0][2], 0);
            assert_eq!(cells[1][2], 0);
            NOW.fetch_add(3, Relaxed);
            assert_eq!(Kotlin_RustFinalizers_Main(owner, 10, 5, 1), 2);
            NOW.fetch_add(2, Relaxed);
            assert_eq!(Kotlin_RustFinalizers_Main(owner, 10, 5, 2), -1);
            assert!(cells.iter().all(|cell| cell[2] != 0));
            Kotlin_RustFinalizers_Destroy(ptr);
        }
    }
}
