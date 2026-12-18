/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Services used during attachment and by the collector. Keep the clock and
//! thread identity shared with the public time APIs and the logging path.
use core::ptr;
use core::sync::atomic::{AtomicUsize, Ordering::*};

#[cfg(target_vendor = "apple")]
type Key = usize;
#[cfg(not(target_vendor = "apple"))]
type Key = u32;
type Destructor = unsafe extern "C" fn(*mut u8);

extern "C" {
    fn abort() -> !;
    #[cfg(target_vendor = "apple")]
    fn clock_gettime_nsec_np(clock: i32) -> u64;
    fn clock_gettime(clock: i32, now: *mut crate::sync::Timespec) -> i32;
    fn pthread_key_create(key: *mut Key, callback: Option<Destructor>) -> i32;
    fn pthread_getspecific(key: Key) -> *mut u8;
    fn pthread_setspecific(key: Key, value: *const u8) -> i32;
    #[cfg(target_vendor = "apple")]
    fn pthread_self() -> *mut u8;
    #[cfg(target_vendor = "apple")]
    fn pthread_threadid_np(thread: *mut u8, id: *mut u64) -> i32;
    #[cfg(target_os = "linux")]
    fn syscall(number: isize, ...) -> isize;
    #[cfg(target_os = "android")]
    fn gettid() -> i32;
    #[cfg(target_os = "android")]
    static Kotlin_printToAndroidLogcat: i32;
    #[cfg(target_os = "android")]
    fn __android_log_print(priority: i32, tag: *const u8, format: *const u8, ...) -> i32;
    fn write(fd: i32, data: *const u8, size: usize) -> isize;
    #[cfg(not(test))]
    fn Kotlin_callsChecker_ignoreDepth() -> *mut usize;
}

// Scope exemptions to the same short operations as CallsCheckerIgnoreGuard.
// The unchecked bitcode module returns null and LTO removes the whole guard.
#[inline]
pub(crate) fn without_checks<R>(action: impl FnOnce() -> R) -> R {
    #[cfg(not(test))]
    unsafe {
        struct Guard(*mut usize);
        impl Drop for Guard {
            fn drop(&mut self) {
                unsafe { *self.0 -= 1 };
            }
        }
        let depth = Kotlin_callsChecker_ignoreDepth();
        if !depth.is_null() {
            *depth += 1;
            let _guard = Guard(depth);
            return action();
        }
    }
    action()
}

#[inline]
fn check(status: i32) {
    if status != 0 {
        unsafe { abort() };
    }
}

// Darwin's libc++ steady_clock uses CLOCK_MONOTONIC_RAW (including sleep).
// CLOCK_UPTIME_RAW would put GCInfo and Kotlin time marks on different axes.
const STEADY: i32 = if cfg!(target_vendor = "apple") { 4 } else { 1 };
const REALTIME: i32 = 0;

#[inline]
fn time(clock: i32) -> i64 {
    let mut ts = core::mem::MaybeUninit::uninit();
    unsafe {
        check(clock_gettime(clock, ts.as_mut_ptr()));
        let ts = ts.assume_init();
        ts.seconds
            .wrapping_mul(1_000_000_000)
            .wrapping_add(ts.nanos)
    }
}

#[export_name = "Kotlin_system_getSteadyTimeNanos"]
pub(crate) extern "C" fn now_ns() -> i64 {
    // Darwin can return the raw nanoseconds without splitting the value
    // into seconds and nanoseconds and then recombining it at each pause.
    #[cfg(target_vendor = "apple")]
    unsafe {
        clock_gettime_nsec_np(STEADY) as i64
    }
    #[cfg(not(target_vendor = "apple"))]
    time(STEADY)
}

#[no_mangle]
extern "C" fn Kotlin_system_getSteadyTimeMicros() -> i64 {
    now_ns() / 1000
}

#[no_mangle]
extern "C" fn Kotlin_system_getSteadyTimeMillis() -> i64 {
    now_ns() / 1_000_000
}

#[no_mangle]
extern "C" fn Kotlin_system_getSystemTimeNanos() -> i64 {
    time(REALTIME)
}

#[export_name = "Kotlin_Rust_threadId"]
pub(crate) extern "C" fn thread_id() -> usize {
    without_checks(|| unsafe {
        #[cfg(target_vendor = "apple")]
        {
            // Giving libpthread the current handle lets it use its cached ID.
            let mut id = 0;
            check(pthread_threadid_np(pthread_self(), &mut id));
            id as usize
        }
        #[cfg(target_os = "android")]
        {
            gettid() as usize
        }
        #[cfg(target_os = "linux")]
        {
            // Kotlin/Native also targets glibc versions before gettid().
            #[cfg(target_arch = "aarch64")]
            const GETTID: isize = 178;
            #[cfg(target_arch = "x86_64")]
            const GETTID: isize = 186;
            syscall(GETTID) as usize
        }
    })
}

#[cold]
pub(crate) fn write_stderr(mut line: &[u8]) {
    without_checks(|| unsafe {
        #[cfg(target_os = "android")]
        if Kotlin_printToAndroidLogcat != 0 {
            __android_log_print(
                6,
                c"Konan_main".as_ptr().cast(),
                c"%.*s".as_ptr().cast(),
                line.len().min(i32::MAX as usize) as i32,
                line.as_ptr(),
            );
            return;
        }
        while !line.is_empty() {
            let count = write(2, line.as_ptr(), line.len());
            if count <= 0 {
                break;
            }
            line = line.get_unchecked(count as usize..);
        }
    });
}

// One process-lifetime key owns each thread's Runtime, including its exit
// callback. No per-thread destructor list or second TLS allocation is needed.
pub(crate) struct ThreadSlot(AtomicUsize);

impl ThreadSlot {
    const EMPTY: usize = usize::MAX;
    const INSTALLING: usize = Self::EMPTY - 1;

    pub(crate) const fn new() -> Self {
        Self(AtomicUsize::new(Self::EMPTY))
    }

    #[cold]
    unsafe fn install(&self, destructor: Destructor) -> Key {
        if self
            .0
            .compare_exchange(Self::EMPTY, Self::INSTALLING, Acquire, Acquire)
            .is_ok()
        {
            let mut key = 0;
            #[cfg(target_os = "linux")]
            {
                // Older glibc loaders can mistakenly reuse key zero for dlerror.
                check(pthread_key_create(&mut key, None));
            }
            check(pthread_key_create(&mut key, Some(destructor)));
            self.0.store(key as usize, Release);
            key
        } else {
            loop {
                let key = self.0.load(Acquire);
                if key < Self::INSTALLING {
                    return key as Key;
                }
                core::hint::spin_loop();
            }
        }
    }

    #[inline]
    pub(crate) fn get(&self) -> *mut u8 {
        let key = self.0.load(Acquire);
        if key < Self::INSTALLING {
            unsafe { pthread_getspecific(key as Key) }
        } else {
            ptr::null_mut()
        }
    }

    pub(crate) fn installed(&self) -> bool {
        self.0.load(Acquire) < Self::INSTALLING
    }

    // The value must remain valid until replaced or passed to the destructor.
    pub(crate) unsafe fn set(&self, value: *mut u8, destructor: Destructor) {
        let key = self.0.load(Acquire);
        let key = if key < Self::INSTALLING {
            key as Key
        } else {
            self.install(destructor)
        };
        check(pthread_setspecific(key, value));
    }
}

// The caller enters and leaves the pool in native state. Pop can run
// arbitrary Objective-C destructors which can in turn call back into Kotlin.
#[cfg(not(test))]
pub(crate) unsafe fn with_pool(action: impl FnOnce()) {
    #[cfg(target_vendor = "apple")]
    extern "C" {
        fn objc_autoreleasePoolPush() -> *mut u8;
        fn objc_autoreleasePoolPop(token: *mut u8);
    }
    #[cfg(target_vendor = "apple")]
    let token = objc_autoreleasePoolPush();
    action();
    #[cfg(target_vendor = "apple")]
    objc_autoreleasePoolPop(token);
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{sync::Barrier, thread};

    #[test]
    fn units_share_a_monotonic_clock() {
        let nanos = now_ns();
        let micros = Kotlin_system_getSteadyTimeMicros();
        let millis = Kotlin_system_getSteadyTimeMillis();
        assert!(micros >= nanos / 1_000);
        assert!(millis >= micros / 1_000);
        assert!(now_ns() / 1_000_000 >= millis);
        assert!(Kotlin_system_getSystemTimeNanos() > 0);
    }

    #[test]
    fn concurrent_install_preserves_identity_and_runs_each_destructor_once() {
        static SLOT: ThreadSlot = ThreadSlot::new();
        static DONE: AtomicUsize = AtomicUsize::new(0);
        unsafe extern "C" fn finish(value: *mut u8) {
            assert!(SLOT.get().is_null());
            assert_eq!(value.addr(), thread_id());
            DONE.fetch_add(1, Relaxed);
        }
        let gate = Barrier::new(16);
        let caller = thread_id();
        thread::scope(|scope| {
            let handles = core::array::from_fn::<_, 16, _>(|_| {
                scope.spawn(|| {
                    let id = thread_id();
                    assert_ne!(id, caller);
                    assert!(SLOT.get().is_null());
                    gate.wait();
                    unsafe { SLOT.set(ptr::without_provenance_mut(id), finish) };
                    assert_eq!(SLOT.get().addr(), id);
                })
            });
            // Wait for pthread exit, including TLS destructors. The scope
            // itself only waits for the Rust closures to return.
            for handle in handles {
                handle.join().unwrap();
            }
        });
        assert!(SLOT.installed());
        assert!(SLOT.get().is_null());
        assert_eq!(DONE.load(Relaxed), 16);
    }
}
