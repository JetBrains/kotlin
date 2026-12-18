/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One synchronized inbox per worker. Moving a job transfers its external
//! references. The worker owns each job until execution or cancellation.

mod futures;
mod notifications;

use crate::sync::{Condvar, Guard, Mutex};
use core::cell::UnsafeCell;
use core::mem::{align_of, size_of, MaybeUninit};
use core::ptr;

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn realloc(ptr: *mut u8, size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

// The C++ launch thunk scopes the autorelease pool and the external result
// handle. Only Kotlin failures make a future THROWN. A foreign exception
// must escape to the caller, including one raised while reporting a failure.
#[cfg(not(test))]
#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_RustWorker_Run(
    launch: crate::exceptions::Callback,
    context: crate::KRef,
    report: Option<crate::exceptions::Callback>,
) -> bool {
    let Some(failure) = crate::exceptions::catch_kotlin(launch, context) else {
        return true;
    };
    // Keep the catch alive through reporting. Its stable handle roots the
    // throwable across safepoints and is released on either return or unwind.
    if let Some(report) = report {
        report(failure.object());
    }
    false
}

// Job is a trivially copyable C++ tagged union. Padding and inactive fields
// can be uninitialized, including the deadline for executeAfter(0).
#[repr(C)]
#[derive(Clone, Copy)]
struct Job {
    words: [MaybeUninit<u64>; 4],
}

#[derive(Clone, Copy)]
struct Timer {
    job: Job,
    sequence: u64,
}

impl Timer {
    // Only positive-delay executeAfter jobs enter the heap. Worker.cpp
    // initializes whenExecute at offset 16 before calling Schedule.
    fn deadline(&self) -> u64 {
        unsafe { self.job.words[2].assume_init() }
    }

    fn precedes(&self, other: &Self) -> bool {
        (self.deadline(), self.sequence) < (other.deadline(), other.sequence)
    }
}

// All buffers are lazy so an idle worker needs no queue allocations.
#[repr(C)]
#[derive(Default)]
struct Queue {
    ready: *mut Job,
    capacity: usize,
    len: usize,
    head: usize,
    timers: *mut Timer,
    timer_capacity: usize,
    timer_len: usize,
    sequence: u64,
    stops: *mut Job,
    stop_capacity: usize,
    stop_len: usize,
}

const _: () = assert!(size_of::<Job>() == 32 && align_of::<Job>() == 8);
const _: () = assert!(size_of::<Queue>() == 88 && align_of::<Queue>() == 8);

#[cold]
unsafe fn grow<T>(buffer: &mut *mut T, capacity: &mut usize) {
    if *capacity > isize::MAX as usize / size_of::<T>() / 2 {
        abort();
    }
    let next = (*capacity * 2).max(8);
    let bytes = next * size_of::<T>();
    let allocation = if *capacity == 0 {
        malloc(bytes)
    } else {
        realloc((*buffer).cast(), bytes)
    };
    if allocation.is_null() {
        abort();
    }
    *buffer = allocation.cast();
    *capacity = next;
}

// Limit retained capacity after bursts on long-lived workers.
const MAX_IDLE_CAPACITY: usize = 256;

impl Queue {
    unsafe fn push(&mut self, job: Job, front: bool) {
        if self.len == self.capacity {
            let old = self.capacity;
            grow(&mut self.ready, &mut self.capacity);
            // The ring was full. Append the wrapped prefix to the old tail,
            // keeping the head in place and the logical order unchanged.
            if self.head != 0 {
                ptr::copy_nonoverlapping(self.ready, self.ready.add(old), self.head);
            }
        }
        let mask = self.capacity - 1;
        let index = if front {
            self.head = self.head.wrapping_sub(1) & mask;
            self.head
        } else {
            (self.head + self.len) & mask
        };
        self.ready.add(index).write(job);
        self.len += 1;
    }

    unsafe fn pop_ready(&mut self) -> Job {
        let job = self.ready.add(self.head).read();
        self.head = (self.head + 1) & (self.capacity - 1);
        self.len -= 1;
        if self.len == 0 && self.capacity > MAX_IDLE_CAPACITY {
            free(self.ready.cast());
            self.ready = ptr::null_mut();
            self.capacity = 0;
            self.head = 0;
        }
        job
    }

    unsafe fn schedule(&mut self, job: Job) {
        if self.timer_len == self.timer_capacity {
            grow(&mut self.timers, &mut self.timer_capacity);
        }
        // Equivalent deadlines retain insertion order, including across growth.
        if self.sequence == u64::MAX {
            abort();
        }
        let timer = Timer {
            job,
            sequence: self.sequence,
        };
        self.sequence += 1;
        let mut index = self.timer_len;
        self.timer_len += 1;
        while index != 0 {
            let parent = (index - 1) / 2;
            let entry = self.timers.add(parent);
            if !timer.precedes(&*entry) {
                break;
            }
            self.timers.add(index).write(entry.read());
            index = parent;
        }
        self.timers.add(index).write(timer);
    }

    unsafe fn pop_timer(&mut self) -> Job {
        let job = self.timers.read().job;
        self.timer_len -= 1;
        if self.timer_len == 0 {
            self.sequence = 0;
            if self.timer_capacity > MAX_IDLE_CAPACITY {
                free(self.timers.cast());
                self.timers = ptr::null_mut();
                self.timer_capacity = 0;
            }
            return job;
        }
        let last = self.timers.add(self.timer_len).read();
        let mut index = 0;
        while index < self.timer_len / 2 {
            let mut child = index * 2 + 1;
            if child + 1 < self.timer_len
                && (*self.timers.add(child + 1)).precedes(&*self.timers.add(child))
            {
                child += 1;
            }
            let entry = self.timers.add(child);
            if !(*entry).precedes(&last) {
                break;
            }
            self.timers.add(index).write(entry.read());
            index = child;
        }
        self.timers.add(index).write(last);
        job
    }
}

unsafe fn check_delayed(queue: &mut Queue, now: u64) -> i64 {
    if queue.timer_len == 0 {
        return -1;
    }
    let deadline = (*queue.timers).deadline();
    if deadline > now {
        return (deadline - now).min(i64::MAX as u64) as i64;
    }
    // Promote exactly one timer. New ready jobs can arrive between calls.
    let job = queue.pop_timer();
    queue.push(job, false);
    if queue.timer_len == 0 {
        // A graceful stop follows the last scheduled job. Dispatch rechecks
        // the timer heap in case a job schedules more work in the meantime.
        for i in 0..queue.stop_len {
            queue.push(queue.stops.add(i).read(), false);
        }
        queue.stop_len = 0;
    }
    0
}

unsafe fn pop(queue: &mut Queue, result: *mut Job) {
    let job = if queue.len > 0 {
        queue.pop_ready()
    } else if queue.timer_len > 0 {
        // Only worker teardown drains timers without waiting for deadlines.
        queue.pop_timer()
    } else if queue.stop_len > 0 {
        // An immediate shutdown cancels every outstanding stop future.
        queue.stop_len -= 1;
        queue.stops.add(queue.stop_len).read()
    } else {
        abort();
    };
    result.write(job);
}

unsafe fn release(queue: &mut Queue) {
    free(queue.ready.cast());
    free(queue.timers.cast());
    free(queue.stops.cast());
}

// The C++ worker embeds an opaque inbox. Its address stays fixed from init
// through teardown. Every call that can lock or wait runs in native state,
// and drops the lock before the caller reenters Kotlin.
#[repr(C)]
struct Inbox {
    mutex: Mutex,
    changed: Condvar,
    queue: UnsafeCell<Queue>,
}

// Producers share only the mutex-protected queue. One owning worker waits,
// promotes timers and dequeues jobs. Teardown starts after all producers exit.
unsafe impl Sync for Inbox {}

const _: () = assert!(size_of::<Inbox>() == 216 && align_of::<Inbox>() == 8);

#[export_name = "Kotlin_RustWorker_Init"]
unsafe extern "C" fn init(storage: *mut Inbox) {
    storage.write(Inbox {
        mutex: Mutex::new(),
        changed: Condvar::new(),
        queue: UnsafeCell::new(Queue::default()),
    });
    let inbox = &*storage;
    inbox.mutex.init();
    inbox.changed.init();
}

#[export_name = "Kotlin_RustWorker_Push"]
unsafe extern "C" fn push(inbox: &Inbox, job: *const Job, front: bool) {
    let _guard = inbox.mutex.lock();
    (*inbox.queue.get()).push(job.read(), front);
    inbox.changed.notify_one();
}

#[export_name = "Kotlin_RustWorker_Schedule"]
unsafe extern "C" fn schedule(inbox: &Inbox, job: *const Job) {
    let _guard = inbox.mutex.lock();
    let queue = &mut *inbox.queue.get();
    let old = (queue.timer_len != 0).then(|| (*queue.timers).deadline());
    queue.schedule(job.read());
    // A later deadline cannot change the owner's current wait.
    if old.is_none_or(|deadline| (*queue.timers).deadline() < deadline) {
        inbox.changed.notify_one();
    }
}

fn now_us() -> u64 {
    crate::platform::now_ns() as u64 / 1000
}

impl Inbox {
    // A negative timeout waits indefinitely, zero polls due timers. A finite
    // budget must survive early notifications, including new earlier timers.
    // Never hold a reference to the queue across a condvar wait.
    unsafe fn wait(&self, guard: &Guard<'_>, timeout: i64) -> bool {
        const MAX_WAIT_US: u64 = 10_000_000_000_000;
        let queue = self.queue.get();
        if (*queue).len != 0 {
            return true;
        }
        let deadline = (timeout > 0).then(|| now_us() + timeout as u64);
        loop {
            let timer = if (*queue).timer_len == 0 {
                -1
            } else {
                check_delayed(&mut *queue, now_us())
            };
            if timer == 0 {
                return true;
            }
            if timeout == 0 {
                return false;
            }
            if deadline.is_none() && timer < 0 {
                self.changed.wait(guard);
            } else {
                let left = deadline.map_or(u64::MAX, |end| end.saturating_sub(now_us()));
                if left == 0 {
                    return false;
                }
                // Casting the no-timer sentinel (-1) gives an unbounded delay.
                self.changed
                    .wait_timeout_us(guard, left.min(timer as u64).min(MAX_WAIT_US));
            }
            if (*queue).len != 0 {
                return true;
            }
            if deadline.is_some_and(|end| now_us() >= end) {
                return false;
            }
        }
    }
}

// processQueue polls only the ready queue. park also considers due timers,
// and leaves the job queued when its caller only wants to observe readiness.
#[export_name = "Kotlin_RustWorker_Next"]
unsafe extern "C" fn next(inbox: &Inbox, timeout: i64, ready_only: bool, result: *mut Job) -> bool {
    let guard = inbox.mutex.lock();
    let queue = inbox.queue.get();
    if (*queue).len == 0 && (ready_only || !inbox.wait(&guard, timeout)) {
        return false;
    }
    if !result.is_null() {
        result.write((*queue).pop_ready());
    }
    true
}

// Keep graceful stops out of the ready ring until the last timer fires.
// Requeuing them as ready work can prevent the owner from ever reaching
// the timer check, even with one stop on a manually parked worker.
#[export_name = "Kotlin_RustWorker_DeferTermination"]
unsafe extern "C" fn defer_termination(inbox: &Inbox, job: *const Job) -> bool {
    let _guard = inbox.mutex.lock();
    let queue = &mut *inbox.queue.get();
    if queue.timer_len == 0 {
        return false;
    }
    if queue.stop_len == queue.stop_capacity {
        grow(&mut queue.stops, &mut queue.stop_capacity);
    }
    queue.stops.add(queue.stop_len).write(job.read());
    queue.stop_len += 1;
    true
}

#[export_name = "Kotlin_RustWorker_Drain"]
unsafe extern "C" fn drain(inbox: &mut Inbox, job: *mut Job) -> bool {
    let queue = inbox.queue.get_mut();
    if queue.len == 0 && queue.timer_len == 0 && queue.stop_len == 0 {
        return false;
    }
    pop(queue, job);
    true
}

#[export_name = "Kotlin_RustWorker_Destroy"]
unsafe extern "C" fn destroy(inbox: &mut Inbox) {
    release(inbox.queue.get_mut());
    inbox.changed.destroy();
    inbox.mutex.destroy();
}

#[cfg(test)]
mod tests {
    extern crate std;

    use self::std::{collections::VecDeque, vec::Vec};
    use super::*;

    fn job(id: u64) -> Job {
        // Leave the other words uninitialized, as in immediate executeAfter.
        let mut job = Job {
            words: [MaybeUninit::uninit(); 4],
        };
        job.words[1].write(id);
        job
    }

    fn timer(id: u64, deadline: u64) -> Job {
        let mut job = job(id);
        job.words[2].write(deadline);
        job
    }

    unsafe fn take(queue: &mut Queue) -> u64 {
        let mut result = MaybeUninit::uninit();
        pop(queue, result.as_mut_ptr());
        result.assume_init().words[1].assume_init()
    }

    fn with_inbox(run: impl FnOnce(&Inbox)) {
        let mut storage = MaybeUninit::uninit();
        unsafe {
            init(storage.as_mut_ptr());
            let inbox = storage.assume_init_mut();
            run(inbox);
            let mut leftover = MaybeUninit::uninit();
            assert!(!drain(inbox, leftover.as_mut_ptr()));
            destroy(inbox);
        }
    }

    fn receive(inbox: &Inbox, timeout: i64, ready_only: bool) -> Option<u64> {
        let mut result = MaybeUninit::uninit();
        unsafe {
            next(inbox, timeout, ready_only, result.as_mut_ptr())
                .then(|| result.assume_init().words[1].assume_init())
        }
    }

    #[test]
    fn concurrent_producers_preserve_per_sender_order_while_owner_parks() {
        with_inbox(|inbox| {
            std::thread::scope(|scope| {
                for sender in 0..4 {
                    scope.spawn(move || {
                        for i in 0..1024 {
                            unsafe { push(inbox, &job(4 * i + sender), false) };
                        }
                    });
                }
                let mut expected = [0; 4];
                for _ in 0..4096 {
                    let id = receive(inbox, 2_000_000, false).unwrap();
                    let index = (id % 4) as usize;
                    assert_eq!(id / 4, expected[index]);
                    expected[index] += 1;
                }
                assert_eq!(expected, [1024; 4]);
            });
        });
    }

    #[test]
    fn earlier_deadline_wakes_a_parked_worker_and_peek_keeps_the_job() {
        with_inbox(|inbox| {
            unsafe { schedule(inbox, &timer(1, u64::MAX)) };
            std::thread::scope(|scope| {
                let owner =
                    scope.spawn(|| unsafe { next(inbox, 2_000_000, false, ptr::null_mut()) });
                std::thread::sleep(std::time::Duration::from_millis(5));
                let deadline = now_us() + 1000;
                unsafe { schedule(inbox, &timer(2, deadline)) };
                assert!(owner.join().unwrap());
                assert!(now_us() >= deadline);
            });
            assert_eq!(receive(inbox, 0, true), Some(2));
            assert_eq!(receive(inbox, 1000, false), None);
            // The distant timer remains pending for cancellation on teardown.
            let mut item = MaybeUninit::uninit();
            unsafe {
                let _guard = inbox.mutex.lock();
                pop(&mut *inbox.queue.get(), item.as_mut_ptr());
                assert_eq!(item.assume_init().words[1].assume_init(), 1);
            }
        });
    }

    #[test]
    fn nonblocking_poll_skips_timers_until_park_promotes_one() {
        with_inbox(|inbox| unsafe {
            schedule(inbox, &timer(1, 0));
            schedule(inbox, &timer(2, 0));
            assert_eq!(receive(inbox, 0, true), None);
            assert!(next(inbox, 0, false, ptr::null_mut()));
            push(inbox, &job(3), true);
            assert_eq!(receive(inbox, 0, true), Some(3));
            assert_eq!(receive(inbox, 0, true), Some(1));
            assert_eq!(receive(inbox, 0, true), None);
            assert_eq!(receive(inbox, 0, false), Some(2));
            assert_eq!(receive(inbox, 0, false), None);
        });
    }

    #[test]
    fn terminating_event_loop_runs_scheduled_jobs_before_exit() {
        with_inbox(|inbox| unsafe {
            let stop = job(2);
            schedule(inbox, &timer(1, now_us() + 1000));
            assert!(defer_termination(inbox, &stop));
            assert_eq!(receive(inbox, 0, true), None);
            assert_eq!(receive(inbox, -1, false), Some(1));
            assert_eq!(receive(inbox, -1, false), Some(2));
            assert!(!defer_termination(inbox, &stop));
        });
    }

    #[test]
    fn manual_parking_and_multiple_stops_do_not_starve_timers() {
        with_inbox(|inbox| unsafe {
            schedule(inbox, &timer(1, 0));
            schedule(inbox, &timer(2, 0));
            for id in 3..20 {
                assert!(defer_termination(inbox, &job(id)));
            }
            assert_eq!(receive(inbox, 0, true), None);
            assert_eq!(receive(inbox, 0, false), Some(1));
            assert_eq!(receive(inbox, 0, true), None);
            assert_eq!(receive(inbox, 0, false), Some(2));
            for id in 3..20 {
                assert_eq!(receive(inbox, 0, true), Some(id));
            }
        });
    }

    #[test]
    fn immediate_shutdown_leaves_timers_and_deferred_stops_for_cancellation() {
        with_inbox(|inbox| unsafe {
            schedule(inbox, &timer(1, u64::MAX));
            assert!(defer_termination(inbox, &job(2)));
            push(inbox, &job(3), true);
            assert_eq!(receive(inbox, 0, false), Some(3));
            let _guard = inbox.mutex.lock();
            let queue = &mut *inbox.queue.get();
            assert_eq!(take(queue), 1);
            assert_eq!(take(queue), 2);
        });
    }

    #[test]
    fn ring_wraparound_and_front_insertion_survive_growth() {
        let mut queue = Queue::default();
        let mut expected = VecDeque::new();
        unsafe {
            for id in 0..8192 {
                let front = id % 7 == 0;
                queue.push(job(id), front);
                if front {
                    expected.push_front(id);
                } else {
                    expected.push_back(id);
                }
                if id % 3 != 0 {
                    assert_eq!(Some(take(&mut queue)), expected.pop_front());
                }
            }
            for id in expected {
                assert_eq!(take(&mut queue), id);
            }
            assert_eq!(queue.len, 0);
            assert!(queue.ready.is_null());
            queue.push(job(42), true);
            assert_eq!(take(&mut queue), 42);
            release(&mut queue);
        }
    }

    #[test]
    fn timers_use_deadline_then_insertion_order_and_promote_one_at_a_time() {
        let mut queue = Queue::default();
        let mut expected = Vec::new();
        unsafe {
            for id in 0..4096 {
                let deadline = 100 + id * 17 % 31;
                queue.schedule(timer(id, deadline));
                expected.push((deadline, id));
            }
            expected.sort_unstable();
            for (deadline, id) in expected {
                assert_eq!(check_delayed(&mut queue, deadline - 1), 1);
                assert_eq!(queue.len, 0);
                assert_eq!(check_delayed(&mut queue, deadline), 0);
                assert_eq!(queue.len, 1);
                assert_eq!(take(&mut queue), id);
            }
            assert_eq!(check_delayed(&mut queue, u64::MAX), -1);
            assert!(queue.timers.is_null());
            queue.schedule(timer(42, 100));
            assert_eq!(check_delayed(&mut queue, 101), 0);
            assert_eq!(take(&mut queue), 42);
            release(&mut queue);
        }
    }

    #[test]
    fn teardown_drains_ready_jobs_before_pending_timers() {
        let mut queue = Queue::default();
        unsafe {
            queue.schedule(timer(4, u64::MAX));
            assert_eq!(check_delayed(&mut queue, 0), i64::MAX);
            queue.schedule(timer(2, 50));
            queue.push(job(1), false);
            assert_eq!(check_delayed(&mut queue, 50), 0);
            queue.schedule(timer(3, 60));
            queue.push(job(0), true);
            for id in 0..5 {
                assert_eq!(take(&mut queue), id);
            }
            assert_eq!((queue.len, queue.timer_len), (0, 0));
            release(&mut queue);
        }
    }
}
