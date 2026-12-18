/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! GCInfo contains the active collection and the most recently completed one.
//! The collector publishes small batches of counters. Only the finalizer and
//! compatibility handles can also write. A Kotlin reader copies a stable generation
//! without taking a lock or changing thread state. Kotlin callbacks and logging
//! always happen after the transaction, since both may reenter the runtime.

use core::hint::spin_loop;
use core::sync::atomic::{fence, AtomicI64, AtomicU64, Ordering::*};

#[cfg(not(test))]
use crate::KRef;
#[cfg(not(test))]
use core::ffi::c_char;

const WARNING: i32 = 2;
const INFO: i32 = 3;
const DEBUG: i32 = 4;
const ABSENT: i64 = -1;

#[cfg(not(test))]
extern "C" {
    static Kotlin_runtimeLogsEnabled: i32;
    static Kotlin_runtimeLogs: [i32; 12];
    fn Kotlin_system_getSteadyTimeNanos() -> i64;
    fn Kotlin_RustStats_log(level: i32, format: *const c_char, ...);
    fn Kotlin_RustStats_check(message: *const c_char, marked: i64, kept: i64);
}

#[inline]
fn enabled(level: i32) -> bool {
    #[cfg(not(test))]
    unsafe {
        // CompilerConstants and Logging.hpp. When logging is disabled the
        // linker can discard the clock queries and all formatting code.
        Kotlin_runtimeLogsEnabled != 0 && Kotlin_runtimeLogs[2] >= level
    }
    #[cfg(test)]
    {
        let _ = level;
        false
    }
}

#[inline]
pub(crate) fn debug_enabled() -> bool {
    enabled(DEBUG)
}

#[inline]
fn now() -> i64 {
    #[cfg(not(test))]
    unsafe {
        Kotlin_system_getSteadyTimeNanos()
    }
    #[cfg(test)]
    {
        static CLOCK: AtomicI64 = AtomicI64::new(0);
        CLOCK.fetch_add(1000, Relaxed)
    }
}

macro_rules! log {
    ($level:expr, $epoch:expr, $format:literal $(, $arg:expr)* $(,)?) => {
        if enabled($level) {
            #[cfg(not(test))]
            unsafe {
                Kotlin_RustStats_log($level, concat!("Epoch #%lld: ", $format, "\0").as_ptr().cast(), $epoch as i64 $(, $arg as i64)*);
            }
            #[cfg(test)]
            let _ = ($epoch, $($arg,)*);
        }
    };
}

#[cold]
fn invalid(message: &'static core::ffi::CStr, marked: i64, kept: i64) {
    #[cfg(not(test))]
    unsafe {
        Kotlin_RustStats_check(message.as_ptr(), marked, kept);
    }
    #[cfg(test)]
    panic!("{message:?} ({marked}, {kept})");
}

// Keep the atomic storage and detached value identical. Every payload access
// is atomic too: retrying a racy plain memcpy would be undefined in Rust.
macro_rules! fields {
    ($($name:ident),+ ; $($pause:ident),+ $(,)?) => {
        #[derive(Clone, Copy)]
        struct Record<T> { $( $name: T, )+ $( $pause: T, )+ }

        impl Record<AtomicI64> {
            const fn empty() -> Self {
                Self { $( $name: AtomicI64::new(ABSENT), )+ $( $pause: AtomicI64::new(ABSENT), )+ }
            }
            fn copy(&self) -> Record<i64> {
                Record {
                    $( $name: self.$name.load(Relaxed), )+
                    $( $pause: self.$pause.load(Acquire), )+
                }
            }
            fn set(&self, value: &Record<i64>) {
                $( self.$name.store(value.$name, Relaxed); )+
                $( self.$pause.store(value.$pause, Relaxed); )+
            }
        }
        impl Record<i64> {
            const EMPTY: Self = Self { $( $name: ABSENT, )+ $( $pause: ABSENT, )+ };
        }
    };
}

// The sole collector publishes each pause timestamp once, in chronological
// order. Read these fields newest first. An acquire observing an event must
// also see all its predecessors. The history generation covers slot reuse
// and all multi-field updates, so neither pause needs a writer reservation.
fields! {
    epoch, start, end, before, after, finalized,
    tls, stack, global, stable, marked,
    kept, swept, bytes, extra_kept, extra_swept, extra_bytes;
    end2, start2, request2, end1, start1, request1,
}

struct History {
    generation: AtomicU64,
    current: Record<AtomicI64>,
    last: Record<AtomicI64>,
}

static HISTORY: History = History::new();

impl History {
    const fn new() -> Self {
        Self {
            generation: AtomicU64::new(0),
            current: Record::empty(),
            last: Record::empty(),
        }
    }

    // Only writers reserve odd generations. Publish the odd generation
    // before payload stores, and the next even generation after all of them.
    #[inline]
    fn write<R>(&self, update: impl FnOnce() -> R) -> R {
        let mut v = self.generation.load(Relaxed);
        loop {
            if v & 1 == 0
                && self
                    .generation
                    .compare_exchange_weak(v, v.wrapping_add(1), Acquire, Relaxed)
                    .is_ok()
            {
                break;
            }
            spin_loop();
            v = self.generation.load(Relaxed);
        }
        fence(Release);
        let result = update();
        self.generation.store(v.wrapping_add(2), Release);
        result
    }

    #[inline]
    fn read<R>(&self, copy: impl Fn() -> R) -> R {
        loop {
            let v = self.generation.load(Acquire);
            if v & 1 == 0 {
                let value = copy();
                fence(Acquire);
                if self.generation.load(Relaxed) == v {
                    return value;
                }
            }
            spin_loop();
        }
    }

    fn find(&self, epoch: i64) -> Option<&Record<AtomicI64>> {
        if epoch == ABSENT {
            return None;
        }
        if self.current.epoch.load(Relaxed) == epoch {
            Some(&self.current)
        } else if self.last.epoch.load(Relaxed) == epoch {
            Some(&self.last)
        } else {
            None
        }
    }

    fn snapshot(&self, id: i32) -> Option<Record<i64>> {
        let slot = match id {
            0 => &self.last,
            1 => &self.current,
            _ => return None,
        };
        let record = self.read(|| slot.copy());
        (record.epoch != ABSENT).then_some(record)
    }

    fn begin(&self, epoch: i64, start: i64, before: usize) -> (bool, bool, i64) {
        self.write(|| {
            let duplicate = self.find(epoch).is_some();
            let overlap = self.current.epoch.load(Relaxed) != ABSENT;
            if overlap {
                self.last.set(&self.current.copy());
                self.current.set(&Record::EMPTY);
            }
            self.current.epoch.store(epoch, Relaxed);
            self.current.start.store(start, Relaxed);
            self.current.before.store(before as i64, Relaxed);
            (duplicate, overlap, self.last.end.load(Relaxed))
        })
    }

    fn finish(&self, epoch: i64, end: i64, after: usize) -> Option<Record<i64>> {
        self.write(|| {
            let slot = self.find(epoch)?;
            slot.end.store(end, Relaxed);
            slot.after.store(after as i64, Relaxed);
            let record = slot.copy();
            if core::ptr::eq(slot, &self.current) {
                self.last.set(&record);
                self.current.set(&Record::EMPTY);
            }
            Some(record)
        })
    }
}

// Read and update optional counters only within a write transaction. Zero
// counts are observable and distinct from a missing stage.
#[inline]
fn add(field: &AtomicI64, amount: u64) {
    field.store(
        field.load(Relaxed).max(0).wrapping_add(amount as i64),
        Relaxed,
    );
}

#[export_name = "Kotlin_RustStats_create"]
pub(crate) extern "C" fn create(epoch: i64, heap_bytes: usize) {
    let start = now();
    let (duplicate, overlap, end) = HISTORY.begin(epoch, start, heap_bytes);
    if duplicate {
        invalid(c"Starting epoch, which already existed", 0, 0);
    }
    if overlap {
        log!(
            WARNING,
            epoch,
            "Starting new GC epoch, while previous is not finished"
        );
    }
    if end == ABSENT {
        log!(INFO, epoch, "Started.");
    } else {
        log!(
            INFO,
            epoch,
            "Started. Time since last GC %lld microseconds.",
            (start - end) / 1000
        );
    }
}

#[export_name = "Kotlin_RustStats_current"]
extern "C" fn current_epoch() -> i64 {
    HISTORY.read(|| HISTORY.current.epoch.load(Relaxed))
}

#[export_name = "Kotlin_RustStats_clear"]
extern "C" fn clear() {
    HISTORY.write(|| {
        HISTORY.current.set(&Record::EMPTY);
        HISTORY.last.set(&Record::EMPTY);
    });
}

#[derive(Clone, Copy)]
#[repr(i32)]
enum Event {
    Request,
    Suspend,
    Resume,
}

// The collector knows the pause at each call site. Only a compatibility
// handle needs to look up an epoch and infer the next available slot.
#[derive(Clone, Copy)]
pub(super) enum Pause {
    First,
    Second,
}

impl Record<AtomicI64> {
    #[inline]
    fn pause(&self, event: Event, time: i64, pause: Option<Pause>) -> Option<i64> {
        let (first, second) = match event {
            Event::Request => (&self.request1, &self.request2),
            Event::Suspend => (&self.start1, &self.start2),
            Event::Resume => (&self.end1, &self.end2),
        };
        let is_second = match pause {
            Some(Pause::First) => false,
            Some(Pause::Second) => true,
            None => first.load(Relaxed) != ABSENT,
        };
        if is_second {
            if pause.is_none() && second.load(Relaxed) != ABSENT {
                return None;
            }
            second.store(time, Release);
        } else {
            first.store(time, Release);
        }
        if !debug_enabled() {
            return Some(ABSENT);
        }
        Some(match (event, is_second) {
            (Event::Request, _) => ABSENT,
            (Event::Suspend, false) => self.request1.load(Relaxed),
            (Event::Suspend, true) => self.request2.load(Relaxed),
            (Event::Resume, false) => self.start1.load(Relaxed),
            (Event::Resume, true) => self.start2.load(Relaxed),
        })
    }
}

#[inline]
fn pause(epoch: i64, event: Event, slot: Option<Pause>) {
    if matches!(event, Event::Request) {
        log!(DEBUG, epoch, "Requested thread suspension");
    }
    let time = now();
    // The Rust collector owns the active epoch until finish. A C++ handle
    // may outlive that epoch, so serialize it against rotation.
    let previous = if slot.is_some() {
        HISTORY.current.pause(event, time, slot)
    } else {
        HISTORY.write(|| {
            HISTORY
                .find(epoch)
                .map_or(Some(ABSENT), |record| record.pause(event, time, None))
        })
    };
    let Some(previous) = previous else {
        invalid(c"GCStatistics support max two pauses per GC epoch", 0, 0);
        return;
    };
    if previous != ABSENT {
        let micros = (time - previous) / 1000;
        match event {
            Event::Suspend => log!(
                DEBUG,
                epoch,
                "Suspended all threads in %lld microseconds",
                micros
            ),
            Event::Resume => log!(
                DEBUG,
                epoch,
                "Resume all threads. Total pause time is %lld microseconds.",
                micros
            ),
            Event::Request => {}
        }
    }
}

#[export_name = "Kotlin_RustStats_pause"]
extern "C" fn compatibility_pause(epoch: i64, event: Event) {
    pause(epoch, event, None);
}

impl Pause {
    #[inline]
    pub(super) fn requested(self, epoch: i64) {
        pause(epoch, Event::Request, Some(self));
    }

    #[inline]
    pub(super) fn suspended(self, epoch: i64) {
        pause(epoch, Event::Suspend, Some(self));
    }

    #[inline]
    pub(super) fn resumed(self, epoch: i64) {
        pause(epoch, Event::Resume, Some(self));
    }
}

#[cold]
pub(super) fn log_thread_roots(epoch: i64, id: usize, stack: u64, tls: u64) {
    log!(
        DEBUG,
        epoch,
        "Collected root set for thread #%lld: stack=%lld tls=%lld",
        id,
        stack,
        tls
    );
}

#[export_name = "Kotlin_RustStats_roots"]
pub(crate) extern "C" fn roots(
    epoch: i64,
    thread_local: u64,
    stack: u64,
    global: u64,
    stable: u64,
) {
    HISTORY.write(|| {
        if let Some(record) = HISTORY.find(epoch) {
            add(&record.tls, thread_local);
            add(&record.stack, stack);
            add(&record.global, global);
            add(&record.stable, stable);
        }
    })
}

#[export_name = "Kotlin_RustStats_marked"]
pub(crate) extern "C" fn marked(epoch: i64, count: u64) {
    HISTORY.write(|| {
        if let Some(record) = HISTORY.find(epoch) {
            add(&record.marked, count);
        }
    })
}

#[export_name = "Kotlin_RustStats_getMarked"]
extern "C" fn get_marked(epoch: i64) -> u64 {
    HISTORY.read(|| {
        HISTORY
            .find(epoch)
            .map_or(0, |r| r.marked.load(Relaxed).max(0) as u64)
    })
}

#[export_name = "Kotlin_RustStats_keptBytes"]
pub(crate) extern "C" fn kept_bytes(epoch: i64) -> usize {
    HISTORY.read(|| {
        HISTORY.find(epoch).map_or(0, |r| {
            r.bytes.load(Relaxed).max(0) as usize + r.extra_bytes.load(Relaxed).max(0) as usize
        })
    })
}

#[export_name = "Kotlin_RustStats_swept"]
pub(crate) extern "C" fn swept(
    epoch: i64,
    extra: bool,
    kept: u64,
    bytes: usize,
    swept: u64,
    marked: u64,
) {
    let missing_mark = HISTORY.write(|| {
        let Some(record) = HISTORY.find(epoch) else {
            return false;
        };
        if extra {
            add(&record.extra_kept, kept);
            add(&record.extra_bytes, bytes as u64);
            add(&record.extra_swept, swept);
            false
        } else {
            add(&record.kept, kept);
            add(&record.bytes, bytes as u64);
            add(&record.swept, swept);
            let missing = record.marked.load(Relaxed) == ABSENT;
            add(&record.marked, marked);
            missing
        }
    });
    if missing_mark {
        invalid(c"Mark must have already happened", 0, 0);
    }
}

#[export_name = "Kotlin_RustStats_finish"]
pub(crate) extern "C" fn finish(epoch: i64, heap_bytes: usize) {
    if let Some(record) = HISTORY.finish(epoch, now(), heap_bytes) {
        if record.marked != ABSENT && record.kept != ABSENT && record.marked != record.kept {
            invalid(c"Mismatch in statistics", record.marked, record.kept);
        }
        if enabled(INFO) {
            record.report();
        }
    }
}

#[export_name = "Kotlin_RustStats_finalizersDone"]
pub(crate) extern "C" fn finalizers_done(epoch: i64) {
    let time = now();
    let end = HISTORY.write(|| {
        let record = HISTORY.find(epoch)?;
        record.finalized.store(time, Relaxed);
        Some(record.end.load(Relaxed))
    });
    if let Some(end) = end {
        if end == ABSENT {
            log!(INFO, epoch, "Finalization is done.");
        } else {
            log!(
                INFO,
                epoch,
                "Finalization is done in %lld microseconds after epoch end.",
                (time - end) / 1000
            );
        }
    }
}

#[export_name = "Kotlin_RustStats_finalizersScheduled"]
pub(crate) extern "C" fn finalizers_scheduled(epoch: i64, count: u64) {
    log!(
        DEBUG,
        epoch,
        "Finalization is scheduled for %lld objects.",
        count
    );
}

impl Record<i64> {
    #[cold]
    fn report(&self) {
        let epoch = self.epoch;
        if self.tls != ABSENT {
            log!(INFO, epoch, "Root set: %lld thread local references, %lld stack references, %lld global references, %lld stable references. In total %lld roots.",
                 self.tls, self.stack, self.global, self.stable, self.tls + self.stack + self.global + self.stable);
        }
        if self.marked != ABSENT {
            log!(INFO, epoch, "Mark: %lld objects.", self.marked);
        }
        if self.extra_kept != ABSENT {
            log!(
                INFO,
                epoch,
                "Sweep extra objects: swept %lld objects, kept %lld objects",
                self.extra_swept,
                self.extra_kept
            );
        }
        if self.kept != ABSENT {
            log!(
                INFO,
                epoch,
                "Sweep: swept %lld objects, kept %lld objects",
                self.swept,
                self.kept
            );
        }
        log!(
            INFO,
            epoch,
            "Heap memory usage: before %lld bytes, after %lld bytes",
            self.before,
            self.after
        );
        for (number, request, start, end) in [
            (1, self.request1, self.start1, self.end1),
            (2, self.request2, self.start2, self.end2),
        ] {
            if request != ABSENT && start != ABSENT {
                log!(
                    INFO,
                    epoch,
                    "Time to pause #%lld: %lld microseconds.",
                    number,
                    (start - request) / 1000
                );
            }
            if request != ABSENT && end != ABSENT {
                log!(
                    INFO,
                    epoch,
                    "Mutators pause time #%lld: %lld microseconds.",
                    number,
                    (end - request) / 1000
                );
            }
        }
        log!(
            INFO,
            epoch,
            "Finished. Total GC epoch time is %lld microseconds.",
            (self.end - self.start) / 1000
        );
    }
}

// Debug stage times are separate from GCInfo. In a normal binary Stage is
// empty after optimization, including the clock reads on both ends.
pub(crate) struct Stage(i64);

impl Stage {
    #[inline]
    pub(crate) fn start() -> Self {
        Self(if debug_enabled() { now() } else { 0 })
    }

    #[inline]
    fn micros(&self) -> i64 {
        (now() - self.0) / 1000
    }

    pub(crate) fn roots(self, epoch: i64, global: u64, stable: u64) {
        log!(
            DEBUG,
            epoch,
            "Collected global root set global=%lld stableRef=%lld in %lld microseconds.",
            global,
            stable,
            self.micros()
        );
    }

    pub(crate) fn mark(self, epoch: i64, marked: u64) {
        log!(
            DEBUG,
            epoch,
            "Marked %lld objects in %lld microseconds.",
            marked,
            self.micros()
        );
    }

    pub(crate) fn weaks(self, epoch: i64, undisposed: u64, alive: u64, nulled: u64) {
        log!(DEBUG, epoch, "Processed special refs in %lld microseconds. %lld are undisposed, %lld are alive, %lld are nulled out",
             self.micros(), undisposed, alive, nulled);
    }

    pub(crate) fn sweep(self, epoch: i64, extra: bool, kept: u64, _bytes: usize, swept: u64) {
        if extra {
            log!(DEBUG, epoch, "Collected %lld extra objects in %lld microseconds. %lld extra objects are kept alive.", swept, self.micros(), kept);
        } else {
            log!(DEBUG, epoch, "Collected %lld heap objects in %lld microseconds. %lld heap objects are kept alive.", swept, self.micros(), kept);
        }
    }
}

#[cfg(not(test))]
extern "C-unwind" {
    fn Kotlin_Internal_GC_GCInfoBuilder_setEpoch(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setStartTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setEndTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseRequestTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseStartTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseEndTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseRequestTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseStartTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseEndTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setPostGcCleanupTime(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setMarkStats(builder: KRef, value: i64);
    fn Kotlin_Internal_GC_GCInfoBuilder_setRootSet(
        builder: KRef,
        tls: i64,
        stack: i64,
        global: i64,
        stable: i64,
    );
    fn Kotlin_Internal_GC_GCInfoBuilder_setSweepStats(
        builder: KRef,
        pool: *const c_char,
        kept: i64,
        swept: i64,
    );
    fn Kotlin_Internal_GC_GCInfoBuilder_setMemoryUsageBefore(
        builder: KRef,
        pool: *const c_char,
        bytes: i64,
    );
    fn Kotlin_Internal_GC_GCInfoBuilder_setMemoryUsageAfter(
        builder: KRef,
        pool: *const c_char,
        bytes: i64,
    );
}

// The Kotlin API requires kept before swept, despite the old C prototype.
// Keep pool names alive even if the builder retains their pointers.
#[cfg(not(test))]
#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Internal_GC_GCInfoBuilder_Fill(builder: KRef, id: i32) {
    let Some(snapshot) = HISTORY.snapshot(id) else {
        return;
    };
    if snapshot.epoch != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setEpoch(builder, snapshot.epoch);
    }
    if snapshot.start != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setStartTime(builder, snapshot.start);
    }
    if snapshot.end != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setEndTime(builder, snapshot.end);
    }
    if snapshot.request1 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseRequestTime(builder, snapshot.request1);
    }
    if snapshot.start1 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseStartTime(builder, snapshot.start1);
    }
    if snapshot.end1 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setFirstPauseEndTime(builder, snapshot.end1);
    }
    if snapshot.request2 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseRequestTime(builder, snapshot.request2);
    }
    if snapshot.start2 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseStartTime(builder, snapshot.start2);
    }
    if snapshot.end2 != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setSecondPauseEndTime(builder, snapshot.end2);
    }
    if snapshot.finalized != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setPostGcCleanupTime(builder, snapshot.finalized);
    }
    if snapshot.marked != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setMarkStats(builder, snapshot.marked);
    }
    if snapshot.tls != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setRootSet(
            builder,
            snapshot.tls,
            snapshot.stack,
            snapshot.global,
            snapshot.stable,
        );
    }
    if snapshot.kept != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setSweepStats(
            builder,
            c"heap".as_ptr(),
            snapshot.kept,
            snapshot.swept,
        );
    }
    if snapshot.extra_kept != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setSweepStats(
            builder,
            c"extra".as_ptr(),
            snapshot.extra_kept,
            snapshot.extra_swept,
        );
    }
    Kotlin_Internal_GC_GCInfoBuilder_setMemoryUsageBefore(
        builder,
        c"heap".as_ptr(),
        snapshot.before,
    );
    if snapshot.after != ABSENT {
        Kotlin_Internal_GC_GCInfoBuilder_setMemoryUsageAfter(
            builder,
            c"heap".as_ptr(),
            snapshot.after,
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::thread;

    #[test]
    fn both_pauses_and_late_finalization_survive_epoch_rotation() {
        clear();
        create(0, 2048);
        assert_eq!(current_epoch(), 0);
        for pause in [Pause::First, Pause::Second] {
            pause.requested(0);
            pause.suspended(0);
            pause.resumed(0);
        }
        roots(0, 3, 5, 0, 0);
        roots(0, 0, 0, 8, 13);
        marked(0, 20);
        swept(0, false, 23, 768, 17, 3);
        swept(0, true, 3, 96, 7, 0);
        assert_eq!(get_marked(0), 23);
        assert_eq!(kept_bytes(0), 864);
        let active = HISTORY.snapshot(1).unwrap();
        assert_eq!(
            (active.tls, active.stack, active.global, active.stable),
            (3, 5, 8, 13)
        );
        assert!(active.request1 < active.start1 && active.start1 < active.end1);
        assert!(
            active.end1 < active.request2
                && active.request2 < active.start2
                && active.start2 < active.end2
        );
        assert_eq!(active.end, ABSENT);
        finish(0, 1024);
        assert_eq!(current_epoch(), ABSENT);
        assert!(HISTORY.snapshot(1).is_none());
        create(1, 1024);
        finalizers_done(0);
        let last = HISTORY.snapshot(0).unwrap();
        assert_eq!((last.epoch, last.before, last.after), (0, 2048, 1024));
        assert!(last.finalized > last.end);
        finish(1, 512);
        finalizers_done(0);
        assert_eq!(HISTORY.snapshot(0).unwrap().finalized, ABSENT);
        assert!(HISTORY.snapshot(2).is_none());
        clear();
    }

    #[test]
    fn readers_never_mix_epochs_or_see_an_incomplete_last_record() {
        let history = History::new();
        thread::scope(|scope| {
            scope.spawn(|| {
                for epoch in 0..10000 {
                    history.begin(epoch, epoch * 2, epoch as usize);
                    for (i, phase) in [(0, Pause::First), (1, Pause::Second)] {
                        let time = epoch * 6 + i * 3;
                        let slot = (epoch % 2 == 0).then_some(phase);
                        history.current.pause(Event::Request, time, slot);
                        history.current.pause(Event::Suspend, time + 1, slot);
                        history.current.pause(Event::Resume, time + 2, slot);
                    }
                    history.finish(epoch, epoch * 2 + 1, epoch as usize + 1);
                }
            });
            for _ in 0..10000 {
                if let Some(snapshot) = history.snapshot(1) {
                    let events = [
                        snapshot.request1,
                        snapshot.start1,
                        snapshot.end1,
                        snapshot.request2,
                        snapshot.start2,
                        snapshot.end2,
                    ];
                    let mut missing = false;
                    for (i, time) in events.into_iter().enumerate() {
                        if time == ABSENT {
                            missing = true;
                        } else {
                            assert!(!missing);
                            assert_eq!(time, snapshot.epoch * 6 + i as i64);
                        }
                    }
                }
                if let Some(snapshot) = history.snapshot(0) {
                    assert_eq!(snapshot.epoch, snapshot.before);
                    assert_eq!(snapshot.start, snapshot.epoch * 2);
                    assert_eq!(snapshot.end, snapshot.start + 1);
                    assert_eq!(snapshot.after, snapshot.epoch + 1);
                }
            }
        });
    }

    #[test]
    fn disabled_stage_timing_does_not_read_the_clock() {
        let stage = Stage::start();
        assert_eq!(stage.0, 0);
        stage.roots(1, 2, 3);
        Stage::start().mark(1, 20);
        Stage::start().weaks(1, 10, 7, 3);
        Stage::start().sweep(1, false, 1, 2, 3);
    }
}
