/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One queue per worker. The caller in Worker.cpp holds the worker mutex
//! (or has exclusive access at teardown). Moving a job transfers its external
//! references. The worker owns each job until execution or cancellation.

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

// Worker.cpp embeds a zero-initialized queue. Both buffers are allocated
// lazily so idle worker threads have no queue allocations.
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
}

const _: () = assert!(size_of::<Job>() == 32 && align_of::<Job>() == 8);
const _: () = assert!(size_of::<Queue>() == 64 && align_of::<Queue>() == 8);

#[cold]
unsafe fn grow<T>(buffer: &mut *mut T, capacity: &mut usize) {
    if *capacity > isize::MAX as usize / size_of::<T>() / 2 {
        abort();
    }
    let next = (*capacity * 2).max(8);
    // Promoting a timer to an empty ready queue can happen in runnable
    // state. Only use realloc for growth by producers in native state.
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

#[export_name = "Kotlin_RustWorker_Push"]
unsafe extern "C" fn push(queue: &mut Queue, job: *const Job, front: bool) {
    queue.push(job.read(), front);
}

#[export_name = "Kotlin_RustWorker_Schedule"]
unsafe extern "C" fn schedule(queue: &mut Queue, job: *const Job) {
    queue.schedule(job.read());
}

#[export_name = "Kotlin_RustWorker_CheckDelayed"]
unsafe extern "C" fn check_delayed(queue: &mut Queue, now: u64) -> i64 {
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
    0
}

#[export_name = "Kotlin_RustWorker_Pop"]
unsafe extern "C" fn pop(queue: &mut Queue, result: *mut Job) {
    let job = if queue.len > 0 {
        queue.pop_ready()
    } else if queue.timer_len > 0 {
        // Only worker teardown drains timers without waiting for deadlines.
        queue.pop_timer()
    } else {
        abort();
    };
    result.write(job);
}

#[export_name = "Kotlin_RustWorker_Release"]
unsafe extern "C" fn release(queue: &mut Queue) {
    free(queue.ready.cast());
    free(queue.timers.cast());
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

    #[test]
    fn ring_wraparound_and_front_insertion_survive_growth() {
        let mut queue = Queue::default();
        let mut expected = VecDeque::new();
        unsafe {
            for id in 0..8192 {
                let front = id % 7 == 0;
                push(&mut queue, &job(id), front);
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
            push(&mut queue, &job(42), true);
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
                schedule(&mut queue, &timer(id, deadline));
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
            schedule(&mut queue, &timer(42, 100));
            assert_eq!(check_delayed(&mut queue, 101), 0);
            assert_eq!(take(&mut queue), 42);
            release(&mut queue);
        }
    }

    #[test]
    fn teardown_drains_ready_jobs_before_pending_timers() {
        let mut queue = Queue::default();
        unsafe {
            schedule(&mut queue, &timer(4, u64::MAX));
            assert_eq!(check_delayed(&mut queue, 0), i64::MAX);
            schedule(&mut queue, &timer(2, 50));
            push(&mut queue, &job(1), false);
            assert_eq!(check_delayed(&mut queue, 50), 0);
            schedule(&mut queue, &timer(3, 60));
            push(&mut queue, &job(0), true);
            for id in 0..5 {
                assert_eq!(take(&mut queue), id);
            }
            assert_eq!((queue.len, queue.timer_len), (0, 0));
            release(&mut queue);
        }
    }
}
