/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! POSIX primitives for the collector and finalizers. Rust's standard
//! library is not linked into Kotlin programs. The native build checks the
//! opaque storage, thread handle and clock ABI against the target headers.

use core::cell::UnsafeCell;
use core::ffi::{c_char, CStr};
use core::marker::PhantomData;
use core::mem::MaybeUninit;
use core::ptr::{null, null_mut};
use core::sync::atomic::{AtomicBool, AtomicU8, Ordering::*};

#[cfg(target_vendor = "apple")]
type Handle = *mut u8;
#[cfg(not(target_vendor = "apple"))]
type Handle = usize;

#[repr(C)]
pub(crate) struct Timespec {
    pub(crate) seconds: i64,
    pub(crate) nanos: i64,
}

extern "C" {
    fn abort() -> !;
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn pthread_create(
        thread: *mut Handle,
        attr: *const u8,
        entry: unsafe extern "C" fn(*mut u8) -> *mut u8,
        arg: *mut u8,
    ) -> i32;
    fn pthread_join(thread: Handle, result: *mut *mut u8) -> i32;
    #[cfg(target_vendor = "apple")]
    fn pthread_setname_np(name: *const c_char) -> i32;
    #[cfg(not(target_vendor = "apple"))]
    fn pthread_setname_np(thread: Handle, name: *const c_char) -> i32;
    #[cfg(not(target_vendor = "apple"))]
    fn pthread_self() -> Handle;

    fn pthread_mutex_init(mutex: *mut u8, attr: *const u8) -> i32;
    fn pthread_mutex_destroy(mutex: *mut u8) -> i32;
    fn pthread_mutex_trylock(mutex: *mut u8) -> i32;
    fn pthread_mutex_lock(mutex: *mut u8) -> i32;
    fn pthread_mutex_unlock(mutex: *mut u8) -> i32;
    fn pthread_cond_init(cond: *mut u8, attr: *const u8) -> i32;
    fn pthread_cond_destroy(cond: *mut u8) -> i32;
    fn pthread_cond_wait(cond: *mut u8, mutex: *mut u8) -> i32;
    fn pthread_cond_signal(cond: *mut u8) -> i32;
    fn pthread_cond_broadcast(cond: *mut u8) -> i32;

    #[cfg(target_vendor = "apple")]
    fn pthread_cond_timedwait_relative_np(
        cond: *mut u8,
        mutex: *mut u8,
        delay: *const Timespec,
    ) -> i32;
}

#[cfg(not(target_vendor = "apple"))]
extern "C" {
    fn pthread_condattr_init(attr: *mut u8) -> i32;
    fn pthread_condattr_setclock(attr: *mut u8, clock: i32) -> i32;
    fn pthread_condattr_destroy(attr: *mut u8) -> i32;
    fn clock_gettime(clock: i32, now: *mut Timespec) -> i32;
    fn pthread_cond_timedwait(cond: *mut u8, mutex: *mut u8, until: *const Timespec) -> i32;
}

#[cfg(not(target_vendor = "apple"))]
const MONOTONIC: i32 = 1;
const BUSY: i32 = 16;
const TIMED_OUT: i32 = if cfg!(target_vendor = "apple") {
    60
} else {
    110
};

#[inline]
fn check(status: i32) {
    // Continuing without the lock or a working GC thread is unsafe.
    if status != 0 {
        unsafe { abort() };
    }
}

struct Start {
    name: &'static CStr,
    entry: unsafe extern "C" fn(*mut u8),
    arg: *mut u8,
}

unsafe extern "C" fn run(data: *mut u8) -> *mut u8 {
    let start = data.cast::<Start>().read();
    free(data);
    #[cfg(target_vendor = "apple")]
    pthread_setname_np(start.name.as_ptr());
    #[cfg(not(target_vendor = "apple"))]
    pthread_setname_np(pthread_self(), start.name.as_ptr());
    (start.entry)(start.arg);
    null_mut()
}

#[must_use = "join the worker before releasing its context"]
pub(crate) struct Thread(Handle);

// A handle has a single owner and join consumes the handle.
unsafe impl Send for Thread {}
unsafe impl Sync for Thread {}

impl Thread {
    /// The caller must keep arg valid until join and synchronize shared data.
    pub(crate) unsafe fn spawn(
        name: &'static CStr,
        entry: unsafe extern "C" fn(*mut u8),
        arg: *mut u8,
    ) -> Self {
        let start = malloc(size_of::<Start>()).cast::<Start>();
        if start.is_null() {
            abort();
        }
        start.write(Start { name, entry, arg });
        let mut handle = MaybeUninit::uninit();
        check(pthread_create(
            handle.as_mut_ptr(),
            null(),
            run,
            start.cast(),
        ));
        Self(handle.assume_init())
    }

    pub(crate) fn join(self) {
        unsafe { check(pthread_join(self.0, null_mut())) }
    }
}

// POSIX synchronization objects must stay at the same address from init
// to destroy. Never copy their representation, even while unlocked.
struct Storage(UnsafeCell<[u64; 8]>);

impl Storage {
    const fn new() -> Self {
        Self(UnsafeCell::new([0; 8]))
    }

    fn raw(&self) -> *mut u8 {
        self.0.get().cast()
    }
}

pub(crate) struct Mutex(Storage);
pub(crate) struct Condvar(Storage);

// Only pthreads accesses the storage after initialization.
unsafe impl Sync for Mutex {}
unsafe impl Sync for Condvar {}

pub(crate) struct Guard<'a> {
    mutex: &'a Mutex,
    // POSIX requires unlock on the locking thread.
    _local: PhantomData<*mut ()>,
}

impl Mutex {
    /// Call init at the final address before use, and never move a live mutex.
    pub(crate) const unsafe fn new() -> Self {
        Self(Storage::new())
    }

    pub(crate) unsafe fn init(&self) {
        check(pthread_mutex_init(self.0.raw(), null()));
    }

    /// Requires exclusive ownership with no waiters.
    pub(crate) unsafe fn destroy(&self) {
        check(pthread_mutex_destroy(self.0.raw()));
    }

    pub(crate) fn lock(&self) -> Guard<'_> {
        unsafe { check(pthread_mutex_lock(self.0.raw())) };
        self.guard()
    }

    fn try_lock(&self) -> Option<Guard<'_>> {
        let status = unsafe { pthread_mutex_trylock(self.0.raw()) };
        if status == BUSY {
            return None;
        }
        check(status);
        Some(self.guard())
    }

    fn guard(&self) -> Guard<'_> {
        Guard {
            mutex: self,
            _local: PhantomData,
        }
    }
}

impl Drop for Guard<'_> {
    fn drop(&mut self) {
        unsafe { check(pthread_mutex_unlock(self.mutex.0.raw())) };
    }
}

impl Condvar {
    /// Call init at the final address before use. Keep the condition variable
    /// at that address and use a single associated mutex for all waiters.
    pub(crate) const unsafe fn new() -> Self {
        Self(Storage::new())
    }

    pub(crate) unsafe fn init(&self) {
        #[cfg(target_vendor = "apple")]
        check(pthread_cond_init(self.0.raw(), null()));
        #[cfg(not(target_vendor = "apple"))]
        {
            let mut storage = 0u64;
            let attr = (&raw mut storage).cast();
            check(pthread_condattr_init(attr));
            check(pthread_condattr_setclock(attr, MONOTONIC));
            check(pthread_cond_init(self.0.raw(), attr));
            check(pthread_condattr_destroy(attr));
        }
    }

    /// Requires exclusive ownership with no waiters.
    pub(crate) unsafe fn destroy(&self) {
        check(pthread_cond_destroy(self.0.raw()));
    }

    pub(crate) fn wait(&self, guard: &Guard<'_>) {
        unsafe { check(pthread_cond_wait(self.0.raw(), guard.mutex.0.raw())) };
    }

    /// Returns true on timeout. Callers must recheck the predicate on every
    /// wake, and recompute the remaining budget after a spurious wake.
    pub(crate) fn wait_timeout_us(&self, guard: &Guard<'_>, micros: u64) -> bool {
        let delay = Timespec {
            seconds: (micros / 1_000_000) as i64,
            nanos: (micros % 1_000_000) as i64 * 1000,
        };
        let mutex = guard.mutex.0.raw();
        let cond = self.0.raw();
        #[cfg(target_vendor = "apple")]
        let status = unsafe { pthread_cond_timedwait_relative_np(cond, mutex, &delay) };
        #[cfg(not(target_vendor = "apple"))]
        let status = unsafe {
            let mut deadline = Timespec {
                seconds: 0,
                nanos: 0,
            };
            check(clock_gettime(MONOTONIC, &mut deadline));
            deadline.seconds += delay.seconds;
            deadline.nanos += delay.nanos;
            if deadline.nanos >= 1_000_000_000 {
                deadline.nanos -= 1_000_000_000;
                deadline.seconds += 1;
            }
            pthread_cond_timedwait(cond, mutex, &deadline)
        };
        if status == TIMED_OUT {
            return true;
        }
        check(status);
        false
    }

    pub(crate) fn notify_one(&self) {
        unsafe { check(pthread_cond_signal(self.0.raw())) };
    }

    pub(crate) fn notify_all(&self) {
        unsafe { check(pthread_cond_broadcast(self.0.raw())) };
    }
}

// A static mutex is initialized on first use and lives until process exit.
// Requiring a static reference pins it even during racing initialization.
pub(crate) struct StaticMutex {
    mutex: Mutex,
    state: AtomicU8,
}

impl StaticMutex {
    pub(crate) const fn new() -> Self {
        Self {
            mutex: unsafe { Mutex::new() },
            state: AtomicU8::new(0),
        }
    }

    pub(crate) fn lock(&'static self) -> Guard<'static> {
        if self.state.load(Acquire) != 2 {
            self.initialize();
        }
        self.mutex.lock()
    }

    // The C++ registry iterator owns its guard through std::unique_lock.
    // Its constructor and destructor can cross the FFI boundary separately.
    pub(crate) fn lock_raw(&'static self) {
        core::mem::forget(self.lock());
    }

    /// Must pair exactly once with lock_raw on the acquiring thread.
    pub(crate) unsafe fn unlock_raw(&'static self) {
        drop(self.mutex.guard());
    }

    pub(crate) fn try_lock(&'static self) -> Option<Guard<'static>> {
        if self.state.load(Acquire) != 2 {
            self.initialize();
        }
        self.mutex.try_lock()
    }

    #[cold]
    fn initialize(&'static self) {
        if self.state.compare_exchange(0, 1, Relaxed, Relaxed).is_ok() {
            unsafe { self.mutex.init() };
            self.state.store(2, Release);
        } else {
            while self.state.load(Acquire) != 2 {
                crate::runtime::yield_thread();
            }
        }
    }
}

static PARK_LOCK: StaticMutex = StaticMutex::new();
static PARK_INITIALIZED: AtomicBool = AtomicBool::new(false);
static PARK_COND: Condvar = unsafe { Condvar::new() };

pub(crate) fn park_for_suspension() {
    let guard = PARK_LOCK.lock();
    // Only the slow path initializes the condition variable. All accesses
    // are serialized by PARK_LOCK, including the first notification.
    if !PARK_INITIALIZED.load(Relaxed) {
        unsafe { PARK_COND.init() };
        PARK_INITIALIZED.store(true, Relaxed);
    }
    while !crate::safepoint::suspension::Kotlin_Rust_suspensionReason().is_null() {
        PARK_COND.wait(&guard);
    }
}

pub(crate) fn wake_suspended() {
    // The request is already clear. Take the lock so no thread can be
    // between its predicate check and the wait when we broadcast.
    let _guard = PARK_LOCK.lock();
    if PARK_INITIALIZED.load(Relaxed) {
        PARK_COND.notify_all();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::thread;

    #[test]
    fn a_worker_can_wake_a_timed_wait_and_be_joined() {
        struct State {
            mutex: Mutex,
            changed: Condvar,
            ready: AtomicBool,
        }

        unsafe extern "C" fn worker(arg: *mut u8) {
            let state = &*arg.cast::<State>();
            let _guard = state.mutex.lock();
            state.ready.store(true, Relaxed);
            state.changed.notify_one();
        }

        unsafe {
            let state = State {
                mutex: Mutex::new(),
                changed: Condvar::new(),
                ready: AtomicBool::new(false),
            };
            state.mutex.init();
            state.changed.init();
            let guard = state.mutex.lock();
            let arg = core::ptr::from_ref(&state).cast_mut().cast();
            let handle = Thread::spawn(c"GC test", worker, arg);
            while !state.ready.load(Relaxed) {
                let expired = state.changed.wait_timeout_us(&guard, 5_000_000);
                assert!(!expired || state.ready.load(Relaxed));
            }
            drop(guard);
            handle.join();
            state.changed.destroy();
            state.mutex.destroy();
        }
    }

    #[test]
    fn timed_wait_can_expire_without_a_notification() {
        unsafe {
            let mutex = Mutex::new();
            let changed = Condvar::new();
            mutex.init();
            changed.init();
            let guard = mutex.lock();
            while !changed.wait_timeout_us(&guard, 1000) {}
            drop(guard);
            changed.destroy();
            mutex.destroy();
        }
    }

    #[test]
    fn racing_first_lock_uses_one_mutex() {
        static LOCK: StaticMutex = StaticMutex::new();
        let held = AtomicBool::new(false);
        thread::scope(|scope| {
            for _ in 0..8 {
                scope.spawn(|| {
                    for _ in 0..128 {
                        let _guard = LOCK.lock();
                        assert!(!held.swap(true, Relaxed));
                        held.store(false, Relaxed);
                    }
                });
            }
        });
    }
}
