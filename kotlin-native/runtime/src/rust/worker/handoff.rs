/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! One receiver can reserve a direct handoff while holding the inbox or
//! future table lock. A semaphore retains an early signal. Once enrolled,
//! the receiver needs neither the lock nor a second queue or table lookup.

use super::abort;
use crate::sync::Guard;
use core::cell::{Cell, UnsafeCell};
use core::mem::MaybeUninit;
use core::ptr::null_mut;
use core::sync::atomic::{
    AtomicU8,
    Ordering::{Acquire, Relaxed, Release},
};

extern "C" {
    fn dispatch_semaphore_create(value: isize) -> *mut u8;
    fn dispatch_semaphore_wait(semaphore: *mut u8, timeout: u64) -> isize;
    fn dispatch_semaphore_signal(semaphore: *mut u8) -> isize;
    fn dispatch_release(object: *mut u8);
}

const IDLE: u8 = 0;
const WAITING: u8 = 1;
const POSTED: u8 = 2;

pub(super) struct Handoff<T> {
    semaphore: Cell<*mut u8>,
    state: AtomicU8,
    value: UnsafeCell<MaybeUninit<T>>,
}

impl<T> Handoff<T> {
    pub(super) const fn new() -> Self {
        Self {
            semaphore: Cell::new(null_mut()),
            state: AtomicU8::new(IDLE),
            value: UnsafeCell::new(MaybeUninit::uninit()),
        }
    }

    // All reservations and sends are serialized by the enclosing lock.
    // A previous receiver can still be moving its payload out after send.
    pub(super) unsafe fn reserve(&self) -> bool {
        if self.state.load(Acquire) != IDLE {
            return false;
        }
        if self.semaphore.get().is_null() {
            let semaphore = dispatch_semaphore_create(0);
            if semaphore.is_null() {
                return false;
            }
            self.semaphore.set(semaphore);
        }
        self.state.store(WAITING, Relaxed);
        true
    }

    // Only the lock holder can observe and fulfill a pending reservation.
    pub(super) fn waiting(&self) -> bool {
        self.state.load(Relaxed) == WAITING
    }

    pub(super) unsafe fn send(&self, guard: Guard<'_>, value: T) {
        (*self.value.get()).write(value);
        self.state.store(POSTED, Release);
        drop(guard);
        dispatch_semaphore_signal(self.semaphore.get());
    }

    // Every successful reservation must receive once, including when
    // POSTED is already visible. Never carry a permit into the next use.
    pub(super) unsafe fn receive(&self) -> T {
        if dispatch_semaphore_wait(self.semaphore.get(), u64::MAX) != 0
            || self.state.load(Acquire) != POSTED
        {
            abort();
        }
        let value = (*self.value.get()).assume_init_read();
        self.state.store(IDLE, Release);
        value
    }

    // Future stripes have process lifetime. An inbox is destroyed after
    // unregistration, once the owner and all submitters have returned.
    pub(super) unsafe fn destroy(&mut self) {
        if !self.semaphore.get().is_null() {
            dispatch_release(self.semaphore.get());
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sync::StaticMutex;

    #[test]
    fn early_signals_are_consumed_once_before_reuse() {
        static LOCK: StaticMutex = StaticMutex::new();
        let mut channel = Handoff::new();
        unsafe {
            for n in 0..1024 {
                let guard = LOCK.lock();
                assert!(channel.reserve());
                assert!(!channel.reserve());
                channel.send(guard, n);
                {
                    let _guard = LOCK.lock();
                    assert!(!channel.reserve());
                }
                assert_eq!(channel.receive(), n);
            }
            channel.destroy();
        }
    }
}
