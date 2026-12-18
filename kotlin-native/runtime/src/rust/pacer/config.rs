/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The Kotlin tuning API shares the live scheduler configuration in all
//! modes. GC.kt validates the numeric ranges before calling these setters.
use crate::KRef;
use core::ptr;
use core::sync::atomic::{AtomicBool, AtomicI32, AtomicI64, AtomicPtr, AtomicU64, Ordering::*};

// GCSchedulerConfig remains shared with Kotlin's tuning API. Its atomic
// storage and enum values are checked in GCImpl.cpp. Read double fields
// by their 64-bit representation without taking a non-atomic snapshot.
#[repr(C)]
pub(super) struct Config {
    pub(super) auto_tune: AtomicBool,
    pub(super) interval_us: AtomicI64,
    pub(super) target: AtomicI64,
    pub(super) utilization: AtomicU64,
    pub(super) min: AtomicI64,
    pub(super) max: AtomicI64,
    pub(super) trigger: AtomicU64,
    pub(super) assists: AtomicI32,
}

const _: () = {
    assert!(size_of::<Config>() == 64 && align_of::<Config>() == 8);
    assert!(core::mem::offset_of!(Config, interval_us) == 8);
    assert!(core::mem::offset_of!(Config, assists) == 56);
};

impl Config {
    pub(super) fn assists_enabled(&self) -> bool {
        self.assists_enabled_if(|| true)
    }

    // Sample the override once. A concurrent change from default to disabled
    // must never look like an explicit request to pause.
    pub(super) fn assists_enabled_if(&self, default: impl FnOnce() -> bool) -> bool {
        match self.assists.load(SeqCst) {
            1 => true,
            2 => false,
            // A fixed or capped target can be smaller than the live set.
            // Pausing on every allocation in that case would prevent progress.
            _ => self.auto_tune.load(SeqCst) && self.max.load(SeqCst) == i64::MAX && default(),
        }
    }
}

// Publish only the config embedded in the process-lifetime GlobalData.
// Local test collectors must never replace it. The Kotlin API cannot run
// until startup has completed, even when no adaptive scheduler is present.
static CONFIG: AtomicPtr<Config> = AtomicPtr::new(ptr::null_mut());

#[no_mangle]
extern "C" fn Kotlin_Rust_installSchedulerConfig(config: *mut Config) {
    CONFIG.store(config, Release);
}

fn tuning() -> &'static Config {
    extern "C" {
        fn abort() -> !;
    }
    unsafe { CONFIG.load(Acquire).as_ref().unwrap_or_else(|| abort()) }
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getTuneThreshold(_: KRef) -> bool {
    tuning().auto_tune.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setTuneThreshold(_: KRef, value: bool) {
    tuning().auto_tune.store(value, SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getRegularGCIntervalMicroseconds(_: KRef) -> i64 {
    tuning().interval_us.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setRegularGCIntervalMicroseconds(_: KRef, value: i64) {
    tuning().interval_us.store(value, SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getTargetHeapBytes(_: KRef) -> i64 {
    tuning().target.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setTargetHeapBytes(_: KRef, value: i64) {
    tuning().target.store(value, SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getMinHeapBytes(_: KRef) -> i64 {
    tuning().min.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setMinHeapBytes(_: KRef, value: i64) {
    tuning().min.store(value, SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getMaxHeapBytes(_: KRef) -> i64 {
    tuning().max.load(SeqCst)
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setMaxHeapBytes(_: KRef, value: i64) {
    tuning().max.store(value, SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getTargetHeapUtilization(_: KRef) -> f64 {
    f64::from_bits(tuning().utilization.load(SeqCst))
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setTargetHeapUtilization(_: KRef, value: f64) {
    tuning().utilization.store(value.to_bits(), SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getHeapTriggerCoefficient(_: KRef) -> f64 {
    f64::from_bits(tuning().trigger.load(SeqCst))
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setHeapTriggerCoefficient(_: KRef, value: f64) {
    tuning().trigger.store(value.to_bits(), SeqCst);
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_getPauseOnTargetHeapOverflow(_: KRef) -> bool {
    tuning().assists_enabled()
}

#[no_mangle]
extern "C" fn Kotlin_native_internal_GC_setPauseOnTargetHeapOverflow(_: KRef, value: bool) {
    tuning().assists.store(if value { 1 } else { 2 }, SeqCst);
}

#[cfg(test)]
pub(super) const fn config() -> Config {
    Config {
        auto_tune: AtomicBool::new(true),
        interval_us: AtomicI64::new(1_000_000),
        target: AtomicI64::new(100),
        utilization: AtomicU64::new(0.5f64.to_bits()),
        min: AtomicI64::new(10),
        max: AtomicI64::new(i64::MAX),
        trigger: AtomicU64::new(0.9f64.to_bits()),
        assists: AtomicI32::new(0),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tuning_roundtrips_and_explicit_assists_override_defaults() {
        static LIVE: Config = config();
        Kotlin_Rust_installSchedulerConfig(ptr::from_ref(&LIVE).cast_mut());
        let gc = ptr::null_mut();
        assert!(Kotlin_native_internal_GC_getPauseOnTargetHeapOverflow(gc));
        Kotlin_native_internal_GC_setTuneThreshold(gc, false);
        Kotlin_native_internal_GC_setRegularGCIntervalMicroseconds(gc, 0);
        Kotlin_native_internal_GC_setTargetHeapBytes(gc, 1024);
        Kotlin_native_internal_GC_setMinHeapBytes(gc, 42);
        Kotlin_native_internal_GC_setMaxHeapBytes(gc, 2048);
        Kotlin_native_internal_GC_setTargetHeapUtilization(gc, 0.625);
        Kotlin_native_internal_GC_setHeapTriggerCoefficient(gc, 0.85);
        assert!(!Kotlin_native_internal_GC_getTuneThreshold(gc));
        assert_eq!(
            Kotlin_native_internal_GC_getRegularGCIntervalMicroseconds(gc),
            0
        );
        assert_eq!(Kotlin_native_internal_GC_getTargetHeapBytes(gc), 1024);
        assert_eq!(Kotlin_native_internal_GC_getMinHeapBytes(gc), 42);
        assert_eq!(Kotlin_native_internal_GC_getMaxHeapBytes(gc), 2048);
        assert_eq!(
            Kotlin_native_internal_GC_getTargetHeapUtilization(gc),
            0.625
        );
        assert_eq!(
            Kotlin_native_internal_GC_getHeapTriggerCoefficient(gc),
            0.85
        );

        assert!(!Kotlin_native_internal_GC_getPauseOnTargetHeapOverflow(gc));
        Kotlin_native_internal_GC_setTuneThreshold(gc, true);
        assert!(!Kotlin_native_internal_GC_getPauseOnTargetHeapOverflow(gc));
        Kotlin_native_internal_GC_setPauseOnTargetHeapOverflow(gc, true);
        assert!(LIVE.assists_enabled());
        Kotlin_native_internal_GC_setPauseOnTargetHeapOverflow(gc, false);
        Kotlin_native_internal_GC_setMaxHeapBytes(gc, i64::MAX);
        assert!(!LIVE.assists_enabled());
    }
}
