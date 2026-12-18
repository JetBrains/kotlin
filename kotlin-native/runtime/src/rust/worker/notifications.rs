/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Future.kt reads a token before scanning its futures. A stale token asks
//! it to retry the scan. After a wait (including a timeout) it scans once
//! more, even when the completed future was outside the requested set.

use super::now_us;
use crate::sync::{Condvar, StaticMutex};
use core::sync::atomic::{AtomicBool, AtomicU64, Ordering::*};

static CHANGES: Notifications = Notifications::new();

pub(super) fn version() -> i32 {
    CHANGES.version()
}

pub(super) fn notify() {
    CHANGES.notify();
}

pub(super) fn wait(token: i32, millis: i32) -> bool {
    CHANGES.wait(token, millis)
}

struct Notifications {
    // Wrapping Kotlin Int version in the high half, number of blocked or
    // enrolling threads in the low half. Both change in one modification order.
    state: AtomicU64,
    lock: StaticMutex,
    changed: Condvar,
    initialized: AtomicBool,
}

impl Notifications {
    const fn new() -> Self {
        Self {
            state: AtomicU64::new(0),
            lock: StaticMutex::new(),
            changed: unsafe { Condvar::new() },
            initialized: AtomicBool::new(false),
        }
    }

    fn version(&self) -> i32 {
        (self.state.load(Acquire) >> 32) as i32
    }

    fn notify(&'static self) {
        // Publish the terminal state. With no multi-future waiters this is
        // the only shared operation, even on the first completion.
        if self.state.fetch_add(1 << 32, Release) as u32 != 0 {
            self.broadcast();
        }
    }

    #[cold]
    #[inline(never)]
    fn broadcast(&'static self) {
        let _guard = self.lock.lock();
        self.changed.notify_all();
    }

    fn wait(&'static self, token: i32, millis: i32) -> bool {
        let current = self.version();
        if current != token || millis == 0 {
            return current == token;
        }

        let deadline = (millis > 0).then(|| now_us() + millis as u64 * 1000);
        let guard = self.lock.lock();
        // Initialized at its permanent address under the lock, before any
        // notifier can observe the first waiter.
        if !self.initialized.load(Relaxed) {
            unsafe { self.changed.init() };
            self.initialized.store(true, Relaxed);
        }

        // If a notification won the race, enrollment observes its new token.
        // Otherwise the notifier sees a waiter and takes this lock, so it
        // cannot broadcast between the predicate check and the atomic wait.
        let previous = self.state.fetch_add(1, Acquire);
        let valid = (previous >> 32) as i32 == token;
        if valid {
            while self.version() == token {
                if let Some(end) = deadline {
                    let left = end.saturating_sub(now_us());
                    if left == 0 || self.changed.wait_timeout_us(&guard, left) {
                        break;
                    }
                } else {
                    self.changed.wait(&guard);
                }
            }
        }
        self.state.fetch_sub(1, Relaxed);
        valid
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{thread, time::Instant};

    #[test]
    fn stale_tokens_retry_and_zero_timeouts_never_park() {
        static CHANGES: Notifications = Notifications::new();
        CHANGES.state.store((u32::MAX as u64) << 32, Relaxed);
        let token = CHANGES.version();
        assert_eq!(token, -1);
        assert!(CHANGES.wait(token, 0));
        CHANGES.notify();
        assert_eq!(CHANGES.version(), 0);
        assert!(!CHANGES.wait(token, 0));
        assert!(!CHANGES.wait(token, -1));
        assert!(!CHANGES.initialized.load(Relaxed));
    }

    #[test]
    fn timeout_finishes_the_wait_without_consuming_a_version() {
        static CHANGES: Notifications = Notifications::new();
        let start = Instant::now();
        assert!(CHANGES.wait(0, 2));
        assert!(start.elapsed().as_millis() >= 1);
        assert_eq!(CHANGES.state.load(Relaxed), 0);
    }

    #[test]
    fn one_completion_wakes_every_registered_waiter() {
        static CHANGES: Notifications = Notifications::new();
        thread::scope(|scope| {
            for _ in 0..4 {
                scope.spawn(|| assert!(CHANGES.wait(0, -1)));
            }
            while CHANGES.state.load(Relaxed) as u32 != 4 {
                thread::yield_now();
            }
            CHANGES.notify();
        });
        assert_eq!(CHANGES.state.load(Relaxed), 1 << 32);
    }
}
