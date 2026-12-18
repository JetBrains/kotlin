/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Runtime election happens before logging and crash handler setup. A losing
//! thread can arrive here before the winner has even started constructing
//! GlobalData. The collector thread starts inside that same constructor.

use crate::sync::{Condvar, StaticMutex};
use crate::{external, heap, platform};
use core::cell::UnsafeCell;
use core::mem::MaybeUninit;
use core::sync::atomic::{AtomicBool, AtomicPtr, AtomicUsize, Ordering::*};

// RustGlobals in mm/GlobalData.cpp. All three owners live until process exit.
#[repr(C)]
pub(crate) struct Globals {
    pub(crate) heap: *const heap::Heap,
    pub(crate) published: *const AtomicPtr<u8>,
    pub(crate) refs: *const external::Chain,
}

const _: () = assert!(size_of::<Globals>() == 24 && core::mem::offset_of!(Globals, refs) == 16);

extern "C" {
    fn abort() -> !;
    fn Kotlin_Rust_constructGlobals(result: *mut u8);
}

static GLOBALS: Gate = Gate::new();

#[export_name = "Kotlin_Rust_initGlobals"]
pub(super) unsafe extern "C" fn init() {
    GLOBALS.initialize(|| {
        let mut result = MaybeUninit::<Globals>::uninit();
        Kotlin_Rust_constructGlobals(result.as_mut_ptr().cast());
        result.assume_init()
    });
}

#[inline]
pub(crate) fn get() -> &'static Globals {
    GLOBALS.get()
}

#[no_mangle]
extern "C" fn Kotlin_Rust_waitGlobals() {
    get();
}

#[no_mangle]
extern "C" fn Kotlin_Rust_canAccessGlobals() -> bool {
    GLOBALS.can_access()
}

const EMPTY: usize = 0;
const READY: usize = usize::MAX;

struct Gate {
    // Between EMPTY and READY, this holds the constructing thread's ID.
    state: AtomicUsize,
    value: UnsafeCell<MaybeUninit<Globals>>,
    lock: StaticMutex,
    changed: Condvar,
    condition_initialized: AtomicBool,
}

// Only the thread that claims EMPTY writes the descriptor. It is immutable
// after release publication. The pointees have their own synchronization.
unsafe impl Sync for Gate {}

impl Gate {
    const fn new() -> Self {
        Self {
            state: AtomicUsize::new(EMPTY),
            value: UnsafeCell::new(MaybeUninit::uninit()),
            lock: StaticMutex::new(),
            changed: unsafe { Condvar::new() },
            condition_initialized: AtomicBool::new(false),
        }
    }

    fn initialize(&'static self, construct: impl FnOnce() -> Globals) {
        let owner = platform::thread_id();
        if matches!(owner, EMPTY | READY)
            || self
                .state
                .compare_exchange(EMPTY, owner, Relaxed, Relaxed)
                .is_err()
        {
            unsafe { abort() }
        }

        let guard = self.lock.lock();
        let value = construct();
        unsafe { (*self.value.get()).write(value) };
        self.state.store(READY, Release);
        let notify = self.condition_initialized.load(Relaxed);
        drop(guard);
        if notify {
            self.changed.notify_all();
        }
    }

    // Constructors can call GlobalData::Instance before the complete object
    // becomes accessible. Only that thread may bypass the readiness check.
    fn can_access(&self) -> bool {
        match self.state.load(Acquire) {
            EMPTY => false,
            READY => true,
            owner => owner == platform::thread_id(),
        }
    }

    #[inline]
    fn get(&'static self) -> &'static Globals {
        let state = self.state.load(Acquire);
        if state != READY {
            self.wait(state);
        }
        unsafe { (*self.value.get()).assume_init_ref() }
    }

    #[cold]
    fn wait(&'static self, state: usize) {
        // A recursive wait would deadlock on the constructor's lock.
        if state != EMPTY && state == platform::thread_id() {
            unsafe { abort() }
        }
        let guard = self.lock.lock();
        while self.state.load(Acquire) != READY {
            // Only callers arriving before construction need a condition.
            if !self.condition_initialized.load(Relaxed) {
                unsafe { self.changed.init() };
                self.condition_initialized.store(true, Relaxed);
            }
            self.changed.wait(&guard);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{thread, time::Instant};

    fn sample() -> Globals {
        Globals {
            heap: core::ptr::without_provenance(8),
            published: core::ptr::without_provenance(16),
            refs: core::ptr::without_provenance(24),
        }
    }

    #[test]
    fn early_waiters_observe_the_complete_descriptor() {
        static GATE: Gate = Gate::new();
        thread::scope(|scope| {
            for _ in 0..8 {
                scope.spawn(|| {
                    let result = GATE.get();
                    assert_eq!(result.heap.addr(), 8);
                    assert_eq!(result.published.addr(), 16);
                    assert_eq!(result.refs.addr(), 24);
                    assert!(GATE.can_access());
                    assert!(core::ptr::eq(GATE.get(), result));
                });
            }
            let start = Instant::now();
            while !GATE.condition_initialized.load(Relaxed) && start.elapsed().as_secs() < 5 {
                thread::yield_now();
            }
            let parked = GATE.condition_initialized.load(Relaxed);
            GATE.initialize(sample);
            assert!(parked);
        });
    }

    #[test]
    fn only_the_owner_can_access_globals_during_construction() {
        static GATE: Gate = Gate::new();
        assert!(!GATE.can_access());
        GATE.initialize(|| {
            assert!(GATE.can_access());
            assert!(!thread::spawn(|| GATE.can_access()).join().unwrap());
            sample()
        });
        assert!(thread::spawn(|| GATE.can_access()).join().unwrap());
        assert_eq!(GATE.get().heap.addr(), 8);
        assert!(!GATE.condition_initialized.load(Relaxed));
    }
}
