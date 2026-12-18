/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Core Foundation sources belong to the pinned Finalizers allocation. The
//! worker attaches its source on each start. The main source advertises
//! availability only after the application has actually pumped its loop.
use super::{main_task, Finalizers, BATCH, BUDGET_US, COOLDOWN_US};
use crate::runtime::run_loop_callback;
use crate::KRef;
use core::ptr::null_mut;
use core::sync::atomic::{AtomicPtr, Ordering::*};

type Perform = unsafe extern "C" fn(KRef);

// Version-zero Core Foundation contexts. No retain/release callback is
// necessary: the owner joins the worker and invalidates the sources before
// freeing their context. The global main loop subscriber lives until exit.
#[repr(C)]
struct SourceContext {
    version: isize,
    info: KRef,
    callbacks: [KRef; 7],
    perform: Perform,
}

#[repr(C)]
struct TimerContext {
    version: isize,
    info: KRef,
    callbacks: [KRef; 3],
}

const _: () = {
    assert!(size_of::<SourceContext>() == 80);
    assert!(size_of::<TimerContext>() == 40);
};

extern "C" {
    static kCFRunLoopDefaultMode: KRef;
    fn CFRunLoopGetCurrent() -> KRef;
    fn CFRunLoopGetMain() -> KRef;
    fn CFRunLoopSourceCreate(allocator: KRef, order: isize, context: *mut SourceContext) -> KRef;
    fn CFRunLoopAddSource(run_loop: KRef, source: KRef, mode: KRef);
    fn CFRunLoopRemoveSource(run_loop: KRef, source: KRef, mode: KRef);
    fn CFRunLoopSourceSignal(source: KRef);
    fn CFRunLoopSourceInvalidate(source: KRef);
    fn CFRunLoopWakeUp(run_loop: KRef);
    fn CFRunLoopRun();
    fn CFRunLoopStop(run_loop: KRef);
    fn CFAbsoluteTimeGetCurrent() -> f64;
    fn CFRunLoopTimerCreate(
        allocator: KRef,
        fire: f64,
        interval: f64,
        flags: usize,
        order: isize,
        callback: unsafe extern "C" fn(KRef, KRef),
        context: *mut TimerContext,
    ) -> KRef;
    fn CFRunLoopAddTimer(run_loop: KRef, timer: KRef, mode: KRef);
    fn CFRunLoopTimerSetNextFireDate(timer: KRef, fire: f64);
    fn CFRunLoopTimerInvalidate(timer: KRef);
    fn CFRelease(object: KRef);
    fn abort() -> !;
}

unsafe fn source(info: KRef, perform: Perform) -> KRef {
    let mut context = SourceContext {
        version: 0,
        info,
        callbacks: [null_mut(); 7],
        perform,
    };
    let result = CFRunLoopSourceCreate(null_mut(), 0, &mut context);
    if result.is_null() {
        abort();
    }
    result
}

pub(super) struct RunLoops {
    main: KRef,
    timer: KRef,
    worker: KRef,
    worker_loop: AtomicPtr<u8>,
}

impl RunLoops {
    pub(super) unsafe fn new(info: KRef, on_main: bool, with_worker: bool) -> Self {
        let (main, timer) = if on_main {
            let main = source(info, perform_main);
            // An effectively dormant repeating timer can be rearmed without
            // allocating a timer for every batch.
            const DISTANT: f64 = 100.0 * 365.0 * 24.0 * 3600.0;
            let mut context = TimerContext {
                version: 0,
                info,
                callbacks: [null_mut(); 3],
            };
            let timer = CFRunLoopTimerCreate(
                null_mut(),
                CFAbsoluteTimeGetCurrent() + DISTANT,
                DISTANT,
                0,
                0,
                timer_fired,
                &mut context,
            );
            if timer.is_null() {
                abort();
            }
            (main, timer)
        } else {
            (null_mut(), null_mut())
        };
        let worker = if with_worker {
            source(info, perform_worker)
        } else {
            null_mut()
        };
        Self {
            main,
            timer,
            worker,
            worker_loop: AtomicPtr::new(null_mut()),
        }
    }

    pub(super) unsafe fn attach_main(&self) {
        if self.main.is_null() {
            return;
        }
        let run_loop = CFRunLoopGetMain();
        CFRunLoopAddTimer(run_loop, self.timer, kCFRunLoopDefaultMode);
        CFRunLoopAddSource(run_loop, self.main, kCFRunLoopDefaultMode);
        self.signal(true);
    }

    pub(super) unsafe fn signal(&self, main: bool) {
        let (source, run_loop) = if main {
            (self.main, CFRunLoopGetMain())
        } else {
            // The mutex protects readiness across registration and removal.
            (self.worker, self.worker_loop.load(Relaxed))
        };
        CFRunLoopSourceSignal(source);
        CFRunLoopWakeUp(run_loop);
    }

    pub(super) unsafe fn run(&self, owner: &Finalizers) {
        crate::platform::with_pool(|| {
            let current = CFRunLoopGetCurrent();
            self.worker_loop.store(current, Relaxed);
            CFRunLoopAddSource(current, self.worker, kCFRunLoopDefaultMode);
            owner.ready();
            loop {
                CFRunLoopRun();
                // A destructor can stop the run loop. Keep the source and
                // its published handle alive until the scheduler shuts down.
                let _guard = owner.mutex.lock();
                if (*owner.state.get()).exiting {
                    break;
                }
            }
            CFRunLoopRemoveSource(current, self.worker, kCFRunLoopDefaultMode);
            self.worker_loop.store(null_mut(), Relaxed);
        });
    }

    pub(super) unsafe fn destroy(&self) {
        if !self.main.is_null() {
            CFRunLoopTimerInvalidate(self.timer);
            CFRunLoopSourceInvalidate(self.main);
            CFRelease(self.timer);
            CFRelease(self.main);
        }
        if !self.worker.is_null() {
            CFRunLoopSourceInvalidate(self.worker);
            CFRelease(self.worker);
        }
    }
}

unsafe extern "C" fn perform_worker(info: KRef) {
    run_loop_callback(|| {
        if !(*info.cast::<Finalizers>()).work() {
            CFRunLoopStop(CFRunLoopGetCurrent());
        }
    });
}

unsafe extern "C" fn timer_fired(_: KRef, info: KRef) {
    run_loop_callback(|| CFRunLoopSourceSignal((*info.cast::<Finalizers>()).loops.main));
}

unsafe extern "C" fn perform_main(info: KRef) {
    let owner = &*info.cast::<Finalizers>();
    if !owner.available.load(Relaxed) {
        owner.available.store(true, Release);
        return;
    }
    run_loop_callback(|| drain_main(owner));
}

unsafe fn drain_main(owner: &Finalizers) {
    let delay = main_task(
        owner,
        BUDGET_US.load(Relaxed).saturating_mul(1000),
        COOLDOWN_US.load(Relaxed).saturating_mul(1000),
        BATCH.load(Relaxed),
    );
    if delay >= 0 {
        CFRunLoopTimerSetNextFireDate(
            owner.loops.timer,
            CFAbsoluteTimeGetCurrent() + delay as f64 / 1e9,
        );
    }
}
