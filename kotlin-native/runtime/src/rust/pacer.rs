/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Only the first mutator to cross each boundary needs to schedule collection.
//! The collector can update both thresholds while mutators run.
mod adaptive;
mod aggressive;
mod assists;
mod config;

pub(crate) use adaptive::{allocated_bytes, current, poll, Scheduler};
use core::sync::atomic::{AtomicUsize, Ordering::*};

#[repr(C)]
#[derive(Default)]
struct Pacer {
    target: AtomicUsize,
    trigger: AtomicUsize,
    // High bits identify the published threshold pair, low bits record pressure.
    state: AtomicUsize,
}

const NONE: u8 = 0;
const COLLECT: u8 = 1;
const PAUSE: u8 = 2;
const UPDATING: usize = 3;

// The GC thread is the sole writer of the thresholds. A fixed target still
// tracks changes to the trigger coefficient.
fn reset_pacer(
    pacer: &Pacer,
    live: usize,
    target: usize,
    utilization: f64,
    min: usize,
    max: usize,
    coefficient: f64,
) -> usize {
    let desired = live as f64 / utilization;
    let target = if utilization > 0.0 && desired.is_finite() {
        (desired as usize).max(min).min(max)
    } else {
        target
    };
    let previous = pacer.state.fetch_or(UPDATING, AcqRel);
    pacer.target.store(target, Relaxed);
    // Rounding a large target through f64 must never hide the hard limit.
    let trigger = ((target as f64 * coefficient) as usize).min(target);
    pacer.trigger.store(trigger, Relaxed);
    pacer
        .state
        .store((previous | UPDATING).wrapping_add(1), Release);
    target
}

fn heap_pressure(pacer: &Pacer, bytes: usize, assists: impl FnOnce() -> bool) -> (u8, usize) {
    let mut state = pacer.state.load(Acquire);
    let target = pacer.target.load(Relaxed);
    // Read the assists policy only at the hard limit, before requesting a pause.
    let pressure = if bytes >= target && (state & UPDATING) < PAUSE as usize && assists() {
        PAUSE
    } else if bytes >= target || bytes >= pacer.trigger.load(Relaxed) {
        COLLECT
    } else {
        return (NONE, 0);
    };
    // A racing reset invalidates this sample. The next allocation report
    // uses fresh thresholds. Never carry a stale pause into a new epoch.
    let generation = state & !UPDATING;
    while state < generation + pressure as usize {
        match pacer
            .state
            .compare_exchange(state, generation | pressure as usize, Relaxed, Relaxed)
        {
            Ok(_) => return (pressure, generation),
            Err(actual) if actual & !UPDATING == generation => state = actual,
            Err(_) => break,
        }
    }
    (NONE, 0)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn pressure(pacer: &Pacer, bytes: usize, assists: bool) -> u8 {
        heap_pressure(pacer, bytes, || assists).0
    }

    #[test]
    fn one_trigger_and_at_most_one_pause_per_epoch() {
        let pacer = Pacer::default();
        let reset = reset_pacer;
        assert_eq!(reset(&pacer, 3, 0, 0.5, 100, 500, 0.9), 100);
        assert_eq!(pressure(&pacer, 89, true), NONE);
        assert_eq!(pressure(&pacer, 90, true), COLLECT);
        assert_eq!(pressure(&pacer, 100, false), NONE);
        assert_eq!(pressure(&pacer, 101, true), PAUSE);
        assert_eq!(pressure(&pacer, 130, true), NONE);
        assert_eq!(reset(&pacer, 150, 0, 0.5, 100, 500, 0.9), 300);
        assert_eq!(pressure(&pacer, 301, true), PAUSE);
        assert_eq!(pressure(&pacer, 275, true), NONE);
        assert_eq!(reset(&pacer, 800, 0, 0.5, 100, 500, 0.9), 500);
        assert_eq!(reset(&pacer, 800, 60, 0.0, 100, 500, 0.5), 60);
        assert_eq!(pressure(&pacer, 30, false), COLLECT);
    }

    #[test]
    fn only_query_assists_when_a_pause_is_possible() {
        let pacer = Pacer::default();
        reset_pacer(&pacer, 10, 0, 0.5, 10, 500, 0.8);
        assert_eq!(heap_pressure(&pacer, 1, || unreachable!()).0, NONE);
        assert_eq!(heap_pressure(&pacer, 16, || unreachable!()).0, COLLECT);
        assert_eq!(heap_pressure(&pacer, 20, || true).0, PAUSE);
        assert_eq!(heap_pressure(&pacer, 25, || unreachable!()).0, NONE);
    }

    #[test]
    fn collection_overtaking_a_report_invalidates_the_decision() {
        let pacer = Pacer::default();
        reset_pacer(&pacer, 10, 0, 0.5, 10, 500, 0.8);
        let report = heap_pressure(&pacer, 20, || {
            reset_pacer(&pacer, 100, 0, 0.5, 10, 500, 0.8);
            true
        });
        assert_eq!(report.0, NONE);
        assert_eq!(pressure(&pacer, 160, true), COLLECT);
        assert_eq!(pressure(&pacer, 200, true), PAUSE);
    }

    #[test]
    fn concurrent_reports_do_not_suppress_the_next_epoch() {
        let pacer = Pacer::default();
        let pauses = AtomicUsize::new(0);
        reset_pacer(&pacer, 10, 0, 0.5, 10, 500, 0.8);
        std::thread::scope(|scope| {
            for _ in 0..8 {
                scope.spawn(|| {
                    for _ in 0..1000 {
                        if pressure(&pacer, 30, true) == PAUSE {
                            pauses.fetch_add(1, Relaxed);
                        }
                    }
                });
            }
        });
        assert_eq!(pauses.load(Relaxed), 1);
        reset_pacer(&pacer, 100, 0, 0.5, 10, 500, 0.8);
        assert_eq!(pressure(&pacer, 30, true), NONE);
        assert_eq!(pressure(&pacer, 160, true), COLLECT);
    }
}
