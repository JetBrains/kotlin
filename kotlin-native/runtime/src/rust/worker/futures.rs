/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Future handles are integer IDs in Kotlin and in the native job queue.
//! Use independent tables for unrelated jobs. Each table shares a lazy
//! condition variable among the consumers that actually have to park.
//! No address into a table survives an unlock, resize or condition wait.

use super::{abort, free, notifications};
use crate::sync::{Condvar, StaticMutex};
use crate::KRef;
use core::cell::UnsafeCell;
use core::ptr::null_mut;
use core::sync::atomic::{
    AtomicU32, AtomicU64,
    Ordering::{Acquire, Relaxed, Release},
};

extern "C" {
    fn calloc(count: usize, size: usize) -> KRef;
}

// Keep in sync with kotlin.native.concurrent.FutureState. A null result
// is valid for a completed job, including a termination request.
const INVALID: u8 = 0;
const SCHEDULED: u8 = 1;
const COMPUTED: u8 = 2;
const CANCELLED: u8 = 3;
const THROWN: u8 = 4;

const STRIPES: usize = 16;
const RECENT: usize = 8;
const RETAINED_CAPACITY: usize = 256;
static NEXT_ID: AtomicU32 = AtomicU32::new(1);
static REGISTRY: [Stripe; STRIPES] = [const { Stripe::new() }; STRIPES];

#[inline]
fn stripe(id: u32) -> &'static Stripe {
    &REGISTRY[id as usize % STRIPES]
}

// The result is an opaque retained ExternalRCRef. Only the producer writes
// it. The consumer moves it out once and Kotlin releases it after dereference.
#[derive(Clone, Copy)]
struct Slot {
    result: KRef,
    id: u32,
    state: u8,
    claimed: bool,
    #[cfg(target_vendor = "apple")]
    direct: bool,
}

const EMPTY: Slot = Slot {
    result: null_mut(),
    id: 0,
    state: INVALID,
    claimed: false,
    #[cfg(target_vendor = "apple")]
    direct: false,
};

const _: () = assert!(size_of::<Slot>() == 16);

struct Table {
    slots: *mut Slot,
    capacity: usize,
    len: usize,
    initialized: bool,
}

impl Table {
    const fn new() -> Self {
        Self {
            slots: null_mut(),
            capacity: 0,
            len: 0,
            initialized: false,
        }
    }

    // The low bits already selected this stripe. Spread old IDs that are
    // still live among the more recent, usually consecutive submissions.
    #[inline]
    fn home(&self, id: u32) -> usize {
        let hash = (id as usize / STRIPES).wrapping_mul(0x9e37_79b9_7f4a_7c15);
        hash >> (self.capacity.leading_zeros() + 1)
    }

    // Capacity is a power of two, at least half the slots are empty, and
    // ID zero always denotes the end of a probe chain.
    #[inline]
    unsafe fn locate(&self, id: u32) -> usize {
        let mut i = self.home(id);
        loop {
            let key = (*self.slots.add(i)).id;
            if key == 0 || key == id {
                return i;
            }
            i = (i + 1) & (self.capacity - 1);
        }
    }

    #[inline]
    unsafe fn find(&self, id: u32) -> Option<*mut Slot> {
        if self.len == 0 || id == 0 {
            return None;
        }
        let slot = self.slots.add(self.locate(id));
        ((*slot).id == id).then_some(slot)
    }

    #[cold]
    unsafe fn grow(&mut self) {
        let old = self.slots;
        let capacity = self.capacity;
        // A stripe can hold at most 2^32 / STRIPES distinct IDs.
        self.capacity = (capacity * 2).max(16);
        self.slots = calloc(self.capacity, size_of::<Slot>()).cast();
        if self.slots.is_null() {
            abort();
        }
        for i in 0..capacity {
            let entry = old.add(i).read();
            if entry.id != 0 {
                self.slots.add(self.locate(entry.id)).write(entry);
            }
        }
        free(old.cast());
    }

    unsafe fn insert(&mut self, id: u32) -> bool {
        if self.len * 2 == self.capacity {
            self.grow();
        }
        let slot = self.slots.add(self.locate(id));
        if (*slot).id != 0 {
            return false; // The ID counter wrapped past a still-live job.
        }
        slot.write(Slot {
            id,
            state: SCHEDULED,
            ..EMPTY
        });
        self.len += 1;
        true
    }

    unsafe fn remove(&mut self, slot: *mut Slot) -> Slot {
        let result = slot.read();
        let mask = self.capacity - 1;
        let mut hole = slot.offset_from_unsigned(self.slots);
        let mut i = (hole + 1) & mask;
        // Move only entries whose original probe crossed the hole. No
        // tombstones accumulate in a long-lived submit/consume loop.
        while (*self.slots.add(i)).id != 0 {
            let entry = self.slots.add(i).read();
            let home = self.home(entry.id);
            if hole.wrapping_sub(home) & mask < i.wrapping_sub(home) & mask {
                self.slots.add(hole).write(entry);
                hole = i;
            }
            i = (i + 1) & mask;
        }
        self.slots.add(hole).write(EMPTY);
        self.len -= 1;
        if self.len == 0 && self.capacity > RETAINED_CAPACITY {
            free(self.slots.cast());
            self.slots = null_mut();
            self.capacity = 0;
        }
        result
    }
}

struct Stripe {
    // Only the lock holder writes recent (full ID, state) pairs. A cache
    // collision sends the reader to the full table.
    recent: [AtomicU64; RECENT],
    lock: StaticMutex,
    ready: Condvar,
    table: UnsafeCell<Table>,
    #[cfg(target_vendor = "apple")]
    direct: super::handoff::Handoff<Slot>,
}

// Only the lock holder accesses the table. Static storage pins both POSIX
// primitives for the lifetime of the process.
unsafe impl Sync for Stripe {}

impl Stripe {
    const fn new() -> Self {
        Self {
            recent: [const { AtomicU64::new(0) }; RECENT],
            lock: StaticMutex::new(),
            ready: unsafe { Condvar::new() },
            table: UnsafeCell::new(Table::new()),
            #[cfg(target_vendor = "apple")]
            direct: super::handoff::Handoff::new(),
        }
    }

    #[inline]
    fn recent(&self, id: u32) -> &AtomicU64 {
        &self.recent[id as usize / STRIPES % RECENT]
    }

    #[inline]
    fn cached(&self, id: u32) -> Option<u8> {
        let pair = self.recent(id).load(Acquire);
        ((pair >> 32) as u32 == id).then_some(pair as u8)
    }

    // Publish the ID and state atomically so a reader can never mistake
    // the previous occupant's state for this job's.
    #[inline]
    fn publish(&self, id: u32, state: u8) {
        self.recent(id)
            .store((u64::from(id) << 32) | u64::from(state), Release);
    }

    unsafe fn insert(&'static self, id: u32) -> bool {
        let _guard = self.lock.lock();
        if !(*self.table.get()).insert(id) {
            return false;
        }
        self.publish(id, SCHEDULED);
        true
    }

    unsafe fn finish(&'static self, id: u32, state: u8, result: KRef) {
        let _guard = self.lock.lock();
        let table = &*self.table.get();
        let Some(slot) = table.find(id) else { abort() };
        if (*slot).state != SCHEDULED {
            abort();
        }
        #[cfg(target_vendor = "apple")]
        if (*slot).direct {
            self.retire(slot);
            self.direct.send(
                _guard,
                Slot {
                    id,
                    state,
                    result,
                    ..EMPTY
                },
            );
            return;
        }
        (*slot).result = result;
        (*slot).state = state;
        self.publish(id, state);
        if (*slot).claimed {
            // A signal for the wrong ID would leave its owner asleep.
            self.ready.notify_all();
        }
    }

    // Call only with the stripe locked. Retire the cached state before
    // releasing the lock, including for cancelled and failed jobs.
    #[inline]
    unsafe fn retire(&self, slot: *mut Slot) -> Slot {
        let result = (*self.table.get()).remove(slot);
        self.publish(result.id, INVALID);
        result
    }

    // Future.consume reads state immediately before asking for the result.
    // Avoid a native transition if it is ready, the lock is free, and the
    // table is small enough that removal neither allocates nor frees.
    #[inline]
    unsafe fn try_result(&'static self, id: u32) -> Option<KRef> {
        if self.cached(id) != Some(COMPUTED) {
            return None;
        }
        crate::platform::without_checks(|| {
            let _guard = self.lock.try_lock()?;
            let table = &*self.table.get();
            if table.capacity > RETAINED_CAPACITY {
                return None;
            }
            let slot = table.find(id)?;
            if (*slot).state != COMPUTED || (*slot).claimed {
                return None;
            }
            Some(self.retire(slot).result)
        })
    }

    unsafe fn take(&'static self, id: u32) -> Slot {
        let guard = self.lock.lock();
        let table = self.table.get();
        let Some(slot) = (*table).find(id) else {
            return EMPTY;
        };
        if (*slot).claimed {
            return EMPTY;
        }
        if (*slot).state != SCHEDULED {
            return self.retire(slot);
        }

        // Claim before releasing the lock. Other consumers must fail, but
        // state queries can still observe the pending job. Direct delivery
        // retires the ID on completion. Additional consumers of other IDs
        // sharing this stripe wait on the condition variable.
        (*slot).claimed = true;
        #[cfg(target_vendor = "apple")]
        if self.direct.reserve() {
            (*slot).direct = true;
            drop(guard);
            return self.direct.receive();
        }
        if !(*table).initialized {
            self.ready.init();
            (*table).initialized = true;
        }
        loop {
            self.ready.wait(&guard);
            // The producer or an unrelated submitter may have resized the
            // table. Only our claim and the integer ID survive the wait.
            let Some(current) = (*table).find(id) else {
                abort()
            };
            if (*current).state != SCHEDULED {
                return self.retire(current);
            }
        }
    }
}

// The worker calls these in native state. Cancellation can run during
// thread teardown after the worker's TLS is gone.
pub(super) unsafe fn create() -> u32 {
    loop {
        let id = NEXT_ID.fetch_add(1, Relaxed);
        if id != 0 && stripe(id).insert(id) {
            return id;
        }
    }
}

pub(super) unsafe fn complete(id: u32, result: KRef, ok: bool) {
    stripe(id).finish(id, if ok { COMPUTED } else { THROWN }, result);
    notifications::notify();
}

pub(super) unsafe fn cancel(id: u32) {
    stripe(id).finish(id, CANCELLED, null_mut());
    notifications::notify();
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_Worker_stateOfFuture(id: u32) -> i32 {
    let shard = stripe(id);
    if let Some(state) = shard.cached(id) {
        return state as i32;
    }
    crate::runtime::with_native(|| {
        let _guard = shard.lock.lock();
        (*shard.table.get())
            .find(id)
            .map_or(INVALID, |s| (*s).state) as i32
    })
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_Worker_consumeFuture(id: u32) -> KRef {
    extern "C-unwind" {
        fn ThrowFutureInvalidState() -> !;
        fn ThrowIllegalStateException() -> !;
    }
    // Remove the entry before any exception can unwind, and never enter
    // Kotlin while holding a stripe lock. A cancellation can race the
    // caller's initial SCHEDULED check in Future.consume.
    let shard = stripe(id);
    if let Some(result) = shard.try_result(id) {
        return result;
    }
    let slot = crate::runtime::with_native(|| shard.take(id));
    match slot.state {
        COMPUTED => slot.result,
        THROWN => ThrowIllegalStateException(),
        CANCELLED => crate::strings::throw_illegal_state(b"Future is cancelled"),
        _ => ThrowFutureInvalidState(),
    }
}

#[no_mangle]
extern "C" fn Kotlin_Worker_versionToken() -> i32 {
    notifications::version()
}

#[cfg(not(test))]
#[no_mangle]
unsafe extern "C" fn Kotlin_Worker_waitForAnyFuture(token: i32, millis: i32) -> bool {
    crate::runtime::with_native(|| notifications::wait(token, millis))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{thread, time::Instant, vec::Vec};

    #[test]
    fn deleting_colliding_ids_preserves_wrapped_probe_chains() {
        unsafe {
            let mut table = Table::new();
            table.grow();
            // Force a cluster extending across the end of the array.
            let ids: Vec<_> = (1..1024)
                .map(|n| n * STRIPES as u32)
                .filter(|&id| table.home(id) == table.capacity - 1)
                .take(7)
                .collect();
            assert_eq!(ids.len(), 7);
            for &id in &ids {
                assert!(table.insert(id));
                assert!(!table.insert(id));
            }
            for index in [1, 4, 0, 6, 3, 5, 2] {
                let id = ids[index];
                let slot = table.find(id).unwrap();
                assert_eq!(table.remove(slot).id, id);
                assert!(table.find(id).is_none());
            }
            assert_eq!(table.len, 0);
            free(table.slots.cast());
        }
    }

    #[test]
    fn claimed_jobs_survive_resizes_and_unrelated_wakeups() {
        static STRIPE: Stripe = Stripe::new();
        const STEP: u32 = STRIPES as u32;
        unsafe {
            for id in [STEP, 2 * STEP] {
                assert!(STRIPE.insert(id));
            }
            thread::scope(|scope| {
                let first = scope.spawn(|| STRIPE.take(STEP).state);
                let second = scope.spawn(|| STRIPE.take(2 * STEP).state);
                let start = Instant::now();
                loop {
                    {
                        let _guard = STRIPE.lock.lock();
                        let table = &*STRIPE.table.get();
                        if (*table.find(STEP).unwrap()).claimed
                            && (*table.find(2 * STEP).unwrap()).claimed
                        {
                            break;
                        }
                    }
                    assert!(start.elapsed().as_secs() < 5);
                    thread::yield_now();
                }

                // Both consumers are enrolled. The losing consumer cannot
                // steal a result, even if it races the producer.
                assert_eq!(STRIPE.take(STEP).state, INVALID);
                for i in 3..=1024 {
                    assert!(STRIPE.insert(i * STEP));
                }
                STRIPE.finish(2 * STEP, THROWN, null_mut());
                assert_eq!(second.join().unwrap(), THROWN);
                for i in 3..=1024 {
                    let id = i * STEP;
                    let result = core::ptr::without_provenance_mut(id as usize);
                    STRIPE.finish(id, COMPUTED, result);
                    assert_eq!(STRIPE.take(id).result, result);
                }
                STRIPE.finish(STEP, CANCELLED, null_mut());
                assert_eq!(first.join().unwrap(), CANCELLED);
            });
            assert_eq!(STRIPE.take(STEP).state, INVALID);
            let _guard = STRIPE.lock.lock();
            let table = &*STRIPE.table.get();
            assert_eq!(table.len, 0);
            assert!(table.slots.is_null());
        }
    }

    #[test]
    fn polling_handles_collisions_and_a_null_result_is_consumed_once() {
        static STRIPE: Stripe = Stripe::new();
        let other = 1 + (RECENT * STRIPES) as u32;
        unsafe {
            assert!(STRIPE.insert(1));
            assert_eq!(STRIPE.cached(1), Some(SCHEDULED));
            STRIPE.finish(1, COMPUTED, null_mut());
            assert!(STRIPE.insert(other));
            assert_eq!(STRIPE.cached(1), None);
            assert_eq!(STRIPE.cached(other), Some(SCHEDULED));
            assert_eq!(STRIPE.try_result(1), None);
            assert_eq!(STRIPE.take(1).state, COMPUTED);
            STRIPE.finish(other, COMPUTED, null_mut());
            assert_eq!(STRIPE.try_result(other), Some(null_mut()));
            assert_eq!(STRIPE.cached(other), Some(INVALID));
            assert_eq!(STRIPE.try_result(other), None);
            assert_eq!(STRIPE.take(other).state, INVALID);
        }
    }

    #[test]
    fn all_terminal_states_invalidate_the_scan_token_and_consume_once() {
        unsafe {
            for state in [COMPUTED, THROWN, CANCELLED] {
                let id = create();
                assert_ne!(id, 0);
                let token = Kotlin_Worker_versionToken();
                if state == CANCELLED {
                    cancel(id);
                } else {
                    complete(id, null_mut(), state == COMPUTED);
                }
                assert!(!notifications::wait(token, 0));
                assert_eq!(stripe(id).take(id).state, state);
                assert_eq!(stripe(id).take(id).state, INVALID);
            }
        }
    }

    #[cfg(target_vendor = "apple")]
    #[test]
    fn direct_and_fallback_cancellations_do_not_cross() {
        static S: Stripe = Stripe::new();
        unsafe {
            for id in 1..=4 {
                assert!(S.insert(id));
            }
            thread::scope(|scope| {
                let mut threads = std::vec::Vec::new();
                for id in 1..=4 {
                    threads.push(scope.spawn(move || {
                        let slot = S.take(id);
                        (slot.id, slot.state, slot.result.addr())
                    }));
                    let start = Instant::now();
                    loop {
                        {
                            let _guard = S.lock.lock();
                            let slot = (*S.table.get()).find(id).unwrap();
                            if (*slot).claimed {
                                assert_eq!((*slot).direct, id == 1);
                                break;
                            }
                        }
                        assert!(start.elapsed().as_secs() < 5);
                        thread::yield_now();
                    }
                }
                for id in [4, 2, 1, 3] {
                    assert_eq!(S.take(id).state, INVALID);
                    match id {
                        1 => S.finish(id, CANCELLED, null_mut()),
                        2 => S.finish(id, THROWN, null_mut()),
                        _ => S.finish(id, COMPUTED, core::ptr::without_provenance_mut(id as usize)),
                    }
                }
                for (id, h) in (1..=4).zip(threads) {
                    let expected = match id {
                        1 => (id, CANCELLED, 0),
                        2 => (id, THROWN, 0),
                        _ => (id, COMPUTED, id as usize),
                    };
                    assert_eq!(h.join().unwrap(), expected);
                    assert_eq!(S.take(id).state, INVALID);
                }
            });
        }
    }
}
