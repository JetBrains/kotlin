/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Non-moving heap with concurrent sweep. A mutator bump-allocates from one
//! private page per size class. The collector detaches both page lists at the
//! final pause. Mutators can allocate new pages and reuse swept pages on resume.
//!
//! Safety contract with AllocatorImpl.cpp:
//! - The heap outlives every mutator. Only its owning thread allocates via a mutator.
//! - One collector holds the GC lock across prepare and both sweeps. At the final
//!   pause all marks are complete and all mutator caches reset before prepare.
//!   Sweep ordinary objects before extra data (finalizers).
//! - Visit and clear require exclusive access (no mutators or collector).
//! - Callbacks do not unwind, allocate in this heap or reach a Kotlin safepoint.

pub(crate) mod finalizers;
mod hooks;
pub(crate) mod objects;
pub(crate) mod sweep;

use core::ffi::c_void;
use core::mem::size_of;
use core::ptr::{self, null_mut};
use core::sync::atomic::{AtomicPtr, AtomicUsize, Ordering};

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

const PAGE_BYTES: usize = 16 * 1024;
const REPORT_BYTES: usize = 8 * 1024;
const MAX_EXACT: usize = 128;
const MAX_SMALL: usize = 2048;
const EXTRA: usize = 32;
const CLASSES: usize = EXTRA + 1;
const LARGE: usize = CLASSES;

// A free run occupies its first dead slot. The links are in address order.
// Live objects need no size, occupancy or free-list metadata of their own.
#[derive(Clone, Copy)]
struct Run {
    end: *mut u8,
    next: *mut Run,
}

struct Page {
    cursor: *mut u8,
    run: Run,
    limit: *mut u8,
    stride: usize,
    class: usize,
    next: *mut Page,
    next_ready: *mut Page,
}

pub struct Heap {
    pages: [AtomicPtr<Page>; 2],
    detached: [AtomicPtr<Page>; 2],
    ready: [AtomicPtr<Page>; CLASSES],
    handoff: [AtomicPtr<Page>; CLASSES],
    deferred: AtomicUsize,
    reserved: AtomicUsize,
    allocated: AtomicUsize,
    scheduler: Option<&'static crate::pacer::Scheduler>,
    #[cfg(test)]
    notify: extern "C" fn(usize),
}

// Put the indexed allocation fast path at offset zero. The two words
// checked during the final pause are adjacent even for idle mutators.
#[repr(C)]
pub struct Mutator {
    pages: [*mut Page; CLASSES],
    heap: *const Heap,
    pending: usize,
    has_cached_pages: bool,
}

impl Mutator {
    pub(crate) fn new(heap: *const Heap) -> Self {
        Self {
            heap,
            pages: [null_mut(); CLASSES],
            pending: 0,
            has_cached_pages: false,
        }
    }
}

const _: () = assert!(size_of::<usize>() == 8 && size_of::<Run>() == 16);

// Exact 8-byte classes up to 128 bytes, then four classes per doubling.
// An oversized object gets a dedicated page that never enters a cache.
#[inline]
fn size_class(bytes: usize) -> (usize, usize) {
    if bytes <= MAX_EXACT {
        let class = (bytes - 1) / 8;
        (class, (class + 1) * 8)
    } else if bytes <= MAX_SMALL {
        let shift = (usize::BITS - 3 - (bytes - 1).leading_zeros()) as usize;
        let bucket = (bytes - 1) >> shift; // 4..=7
        (16 + (shift - 5) * 4 + bucket - 4, (bucket + 1) << shift)
    } else {
        (LARGE, bytes)
    }
}

unsafe fn zeroed(bytes: usize) -> *mut u8 {
    let ptr = calloc(1, bytes);
    if ptr.is_null() {
        abort();
    }
    ptr
}

#[export_name = "Kotlin_RustHeap_Create"]
pub unsafe extern "C" fn create(#[cfg(test)] notify: extern "C" fn(usize)) -> *mut Heap {
    let heap = zeroed(size_of::<Heap>()).cast::<Heap>();
    heap.write(Heap {
        pages: [const { AtomicPtr::new(null_mut()) }; 2],
        detached: [const { AtomicPtr::new(null_mut()) }; 2],
        ready: [const { AtomicPtr::new(null_mut()) }; CLASSES],
        handoff: [const { AtomicPtr::new(null_mut()) }; CLASSES],
        deferred: AtomicUsize::new(0),
        reserved: AtomicUsize::new(0),
        allocated: AtomicUsize::new(0),
        scheduler: crate::pacer::current(),
        #[cfg(test)]
        notify,
    });
    heap
}

#[export_name = "Kotlin_RustHeap_CreateMutator"]
pub unsafe extern "C" fn create_mutator(heap: *const Heap) -> *mut Mutator {
    let mutator = zeroed(size_of::<Mutator>()).cast::<Mutator>();
    (*mutator).heap = heap;
    mutator
}

#[export_name = "Kotlin_RustHeap_DestroyMutator"]
pub unsafe extern "C" fn destroy_mutator(mutator: *mut Mutator) {
    handoff_mutator(&*mutator);
    free(mutator.cast());
}

pub(crate) unsafe fn handoff_mutator(mutator: &Mutator) {
    // ThreadRegistry serializes detachment with reset_mutator, so we never
    // hand off an unswept page. A concurrent detach can replace our handoff,
    // but both pages stay on the heap list.
    let heap = &*mutator.heap;
    if mutator.has_cached_pages {
        for (slot, &page) in heap.handoff.iter().zip(&mutator.pages) {
            if !page.is_null() && ((*page).cursor != (*page).run.end || !(*page).run.next.is_null())
            {
                slot.store(page, Ordering::Release);
            }
        }
    }
    // Never call the scheduler while unregistering in native state.
    if mutator.pending != 0 {
        heap.deferred.fetch_add(mutator.pending, Ordering::Relaxed);
    }
}

#[export_name = "Kotlin_RustHeap_ResetMutator"]
pub unsafe extern "C" fn reset_mutator(mutator: &mut Mutator) {
    // Reporting clears pending without releasing pages. Conversely a
    // dedicated large allocation leaves pending bytes but no cached page.
    if mutator.has_cached_pages {
        mutator.pages = [null_mut(); CLASSES];
        mutator.has_cached_pages = false;
    }
    if mutator.pending != 0 {
        mutator.pending = 0;
    }
}

#[export_name = "Kotlin_RustHeap_ReservedBytes"]
pub extern "C" fn reserved_bytes(heap: &Heap) -> usize {
    heap.reserved.load(Ordering::Relaxed)
}

// Prepend a chain without losing concurrent pushes (or pops on the ready
// stack). The producer owns the last link until publication.
unsafe fn publish(head: &AtomicPtr<Page>, first: *mut Page, link: *mut *mut Page) {
    let mut prev = head.load(Ordering::Relaxed);
    loop {
        link.write(prev);
        match head.compare_exchange_weak(prev, first, Ordering::Release, Ordering::Relaxed) {
            Ok(_) => return,
            Err(actual) => prev = actual,
        }
    }
}

unsafe fn new_page(heap: &Heap, class: usize, stride: usize) -> *mut Page {
    let header = size_of::<Page>();
    let bytes = if class == LARGE {
        header + stride
    } else {
        PAGE_BYTES
    };
    let page = zeroed(bytes).cast::<Page>();
    let start = page.add(1).cast::<u8>();
    let limit = start.add((bytes - header) / stride * stride);
    (*page).cursor = start;
    (*page).run.end = limit;
    (*page).limit = limit;
    (*page).stride = stride;
    (*page).class = class;
    heap.reserved.fetch_add(bytes, Ordering::Relaxed);

    let head = &heap.pages[(class == EXTRA) as usize];
    publish(head, page, &raw mut (*page).next);
    page
}

unsafe fn acquire_page(heap: &Heap, class: usize, stride: usize) -> *mut Page {
    // Single slots let departing threads pass on unused space without
    // pushing onto the ready stack (which would reintroduce ABA).
    let slot = heap.handoff.get_unchecked(class);
    if !slot.load(Ordering::Relaxed).is_null() {
        let page = slot.swap(null_mut(), Ordering::Acquire);
        if !page.is_null() {
            return page;
        }
    }
    // Only the collector publishes here, at most once per surviving page.
    // No ABA: a popped page cannot be freed or republished and its next_ready
    // link remains immutable until the next final pause.
    let head = heap.ready.get_unchecked(class);
    let mut page = head.load(Ordering::Acquire);
    while !page.is_null() {
        let next = (*page).next_ready;
        match head.compare_exchange_weak(page, next, Ordering::Acquire, Ordering::Acquire) {
            Ok(_) => return page,
            Err(actual) => page = actual,
        }
    }
    new_page(heap, class, stride)
}

#[cold]
#[inline(never)]
unsafe fn refill(mutator: &mut Mutator, class: usize, stride: usize) -> *mut Page {
    let heap = &*mutator.heap;
    // Thousands of short-lived threads can otherwise allocate below the
    // reporting threshold and never trigger the scheduler.
    if heap.deferred.load(Ordering::Relaxed) != 0 {
        mutator.pending += heap.deferred.swap(0, Ordering::Relaxed);
    }
    if class == LARGE {
        return new_page(heap, class, stride);
    }
    let cache = mutator.pages.get_unchecked_mut(class);
    let mut page = *cache;
    if page.is_null() || (*page).run.next.is_null() {
        page = acquire_page(heap, class, stride);
        *cache = page;
        mutator.has_cached_pages = true;
    }
    if (*page).cursor == (*page).run.end {
        // Fresh pages and the unconsumed portion of a handed-off run are
        // already zero. Zero the next recycled run outside the GC pause.
        let next = (*page).run.next;
        let start = next.cast::<u8>();
        (*page).cursor = start;
        (*page).run = next.read();
        ptr::write_bytes(start, 0, (*page).run.end.offset_from_unsigned(start));
    }
    page
}

// Keep the scheduler's policy checks out of each inlined allocation.
// Only completed batches need the shared counter or the scheduler.
#[cold]
#[inline(never)]
fn report(heap: &Heap, pending: &mut usize) {
    let bytes = core::mem::take(pending);
    let allocated = heap.allocated.fetch_add(bytes, Ordering::Relaxed) + bytes;
    if let Some(scheduler) = heap.scheduler {
        crate::pacer::allocated_bytes(scheduler, allocated);
    }
    #[cfg(test)]
    (heap.notify)(allocated);
}

#[inline(always)]
pub(crate) unsafe fn allocate(mutator: &mut Mutator, bytes: usize, extra: bool) -> *mut u8 {
    if bytes < size_of::<Run>()
        || bytes > isize::MAX as usize - size_of::<Page>()
        || bytes % size_of::<usize>() != 0
    {
        abort();
    }
    let (class, stride) = if extra {
        // ExtraObjectCell has one fixed, pointer-aligned size across this binary.
        if bytes > MAX_SMALL {
            abort();
        }
        (EXTRA, bytes)
    } else {
        size_class(bytes)
    };
    let page = if class == LARGE {
        refill(mutator, class, stride)
    } else {
        let page = *mutator.pages.get_unchecked(class);
        if page.is_null() || (*page).cursor == (*page).run.end {
            refill(mutator, class, stride)
        } else {
            page
        }
    };
    let result = (*page).cursor;
    (*page).cursor = result.add(stride);
    mutator.pending += stride;
    if mutator.pending >= REPORT_BYTES {
        report(&*mutator.heap, &mut mutator.pending);
    }
    result
}

// Visit all occupied slots in ascending order, skipping entire free runs.
// The callback may overwrite dead slots already visited, including old free
// runs, because the iterator has read their successors.
unsafe fn for_each_slot(page: *mut Page, mut visit: impl FnMut(*mut u8)) {
    let mut slot = page.add(1).cast::<u8>();
    let mut cursor = (*page).cursor;
    let mut run = (*page).run;
    let limit = (*page).limit;
    while slot < limit {
        if slot == cursor {
            slot = run.end;
            if run.next.is_null() {
                cursor = limit;
            } else {
                cursor = run.next.cast();
                run = run.next.read();
            }
        } else {
            visit(slot);
            slot = slot.add((*page).stride);
        }
    }
}

#[export_name = "Kotlin_RustHeap_Visit"]
pub unsafe extern "C" fn visit(
    heap: &Heap,
    extra: bool,
    context: *mut c_void,
    callback: extern "C" fn(*mut c_void, *mut u8),
) {
    for lists in [&heap.pages, &heap.detached] {
        let mut page = lists[extra as usize].load(Ordering::Acquire);
        while !page.is_null() {
            for_each_slot(page, |slot| callback(context, slot));
            page = (*page).next;
        }
    }
}

unsafe fn append_run(tail: *mut *mut Run, start: *mut u8, end: *mut u8) -> *mut *mut Run {
    let run = start.cast::<Run>();
    run.write(Run {
        end,
        next: null_mut(),
    });
    tail.write(run);
    &raw mut (*run).next
}

#[derive(Default)]
struct KeptStats {
    count: u64,
    bytes: usize,
    black_allocations: u64,
}

// A single forward pass coalesces adjacent dead slots and old free runs.
// Return the number of bytes retained in this page.
unsafe fn sweep_page(
    page: *mut Page,
    extra: bool,
    retain: &mut impl FnMut(*mut u8, bool) -> bool,
    batch: Option<&mut KeptStats>,
) -> usize {
    let start = page.add(1).cast::<u8>();
    let mut gap = start;
    let mut head = null_mut();
    let mut tail = &raw mut head;
    let mut live = 0;
    // Heap descriptors are 8-byte aligned. In exact classes and dedicated
    // allocations the stride is the object size, so marked objects need no
    // TypeInfo loads or individual callbacks for GC statistics.
    let exact = batch.is_some() && ((*page).class < MAX_EXACT / 8 || (*page).class == LARGE);
    let mut marked_count = 0;
    let mut black_allocations = 0;
    for_each_slot(page, |slot| {
        // The Rust collector uses a single pointer immediately before ObjHeader.
        // Extra objects instead have a finalizer link, which must stay intact.
        // The final pause ended marking, so no writer competes with the
        // collector. Keep accesses atomic for concurrent mark queries.
        let mark = slot.cast::<AtomicPtr<u8>>();
        let link = if extra {
            null_mut()
        } else {
            (*mark).load(Ordering::Relaxed)
        };
        let marked = !link.is_null();
        if marked {
            // Black allocations bypass the mark stack and its object counter.
            black_allocations += (link == crate::gc::ALLOCATED) as u64;
            (*mark).store(null_mut(), Ordering::Relaxed);
        }
        if marked && exact {
            marked_count += 1;
        } else if !retain(slot, marked) {
            return;
        }
        if gap < slot {
            tail = append_run(tail, gap, slot);
        }
        gap = slot.add((*page).stride);
        live += (*page).stride;
    });
    if let Some(batch) = batch {
        batch.black_allocations += black_allocations;
        batch.count += marked_count;
        batch.bytes += marked_count as usize * (*page).stride;
    }
    if live != 0 {
        if gap < (*page).limit {
            append_run(tail, gap, (*page).limit);
        }
        (*page).cursor = start;
        (*page).run = Run {
            end: start,
            next: head,
        };
    }
    live
}

fn reset_caches(heap: &Heap) {
    for slot in heap.ready.iter().chain(&heap.handoff) {
        slot.store(null_mut(), Ordering::Relaxed);
    }
    heap.deferred.store(0, Ordering::Relaxed);
    heap.allocated.store(0, Ordering::Relaxed);
}

#[export_name = "Kotlin_RustHeap_Prepare"]
pub unsafe extern "C" fn prepare(heap: &Heap) {
    // Suspended. Work here is independent of the number of pages and objects.
    reset_caches(heap);
    for (active, detached) in heap.pages.iter().zip(&heap.detached) {
        let pages = active.swap(null_mut(), Ordering::Acquire);
        if !detached.swap(pages, Ordering::Release).is_null() {
            abort(); // The previous sweep must have finished.
        }
    }
}

unsafe fn sweep(
    heap: &Heap,
    extra: bool,
    mut retain: impl FnMut(*mut u8, bool) -> bool,
    mut batch: Option<&mut KeptStats>,
) {
    let mut current = heap.detached[extra as usize].swap(null_mut(), Ordering::Acquire);
    let mut kept: *mut Page = null_mut();
    let mut tail = &raw mut kept;
    let mut released = 0;
    let mut live = 0;
    while !current.is_null() {
        let page = current;
        current = (*page).next;
        let bytes = sweep_page(page, extra, &mut retain, batch.as_deref_mut());
        if bytes == 0 {
            released += if (*page).class == LARGE {
                size_of::<Page>() + (*page).stride
            } else {
                PAGE_BYTES
            };
            free(page.cast());
        } else {
            live += bytes;
            // Mutators never access the heap-list link. We may finish the
            // chain after handing the page's free runs to another thread.
            tail.write(page);
            tail = &raw mut (*page).next;
            if !(*page).run.next.is_null() {
                // Dedicated large allocations have exactly one slot, hence
                // can never have both live bytes and a free run.
                let head = heap.ready.get_unchecked((*page).class);
                publish(head, page, &raw mut (*page).next_ready);
            }
        }
    }
    if !kept.is_null() {
        publish(&heap.pages[extra as usize], kept, tail);
    }
    // Preserve allocation and reservation changes made since the pause.
    heap.reserved.fetch_sub(released, Ordering::Relaxed);
    heap.allocated.fetch_add(live, Ordering::Relaxed);
}

#[export_name = "Kotlin_RustHeap_Clear"]
pub unsafe extern "C" fn clear(heap: &Heap) {
    // Tests may clear between preparation and sweep. No finalizer callbacks
    // are needed when tearing down the entire heap.
    reset_caches(heap);
    for head in heap.pages.iter().chain(&heap.detached) {
        let mut page = head.swap(null_mut(), Ordering::Acquire);
        while !page.is_null() {
            let next = (*page).next;
            free(page.cast());
            page = next;
        }
    }
    heap.reserved.store(0, Ordering::Relaxed);
}

#[export_name = "Kotlin_RustHeap_Destroy"]
pub unsafe extern "C" fn destroy(heap: *mut Heap) {
    clear(&*heap);
    free(heap.cast());
}

#[cfg(test)]
mod tests {
    extern crate std;

    use self::std::{collections::BTreeMap, slice, thread, vec::Vec};
    use super::*;

    extern "C" fn ignore(_: usize) {}

    fn keep_marked(_: *mut u8, marked: bool) -> bool {
        marked
    }

    unsafe fn collect(heap: &Heap) -> KeptStats {
        prepare(heap);
        let mut batch = KeptStats::default();
        sweep(heap, false, keep_marked, Some(&mut batch));
        batch
    }

    type Slots = BTreeMap<*mut u8, usize>;

    unsafe fn snapshot(heap: &Heap, extra: bool) -> Slots {
        extern "C" fn record(out: *mut c_void, slot: *mut u8) {
            unsafe {
                let ptr = slot.cast::<usize>();
                let id = ptr.add(1).read();
                (*out.cast::<Slots>()).insert(slot, id);
            }
        }
        let mut found = Slots::new();
        visit(heap, extra, (&raw mut found).cast(), record);
        found
    }

    #[test]
    fn reset_releases_pages_even_at_the_reporting_boundary() {
        unsafe {
            let heap = create(ignore);
            let thread = create_mutator(heap);
            let cache = &mut *thread;
            for _ in 0..REPORT_BYTES / 32 {
                allocate(cache, 32, false);
            }
            assert_eq!(cache.pending, 0);
            assert!(cache.has_cached_pages);
            assert!(!cache.pages[size_class(32).0].is_null());
            reset_mutator(cache);
            assert!(!cache.has_cached_pages);
            assert!(cache.pages.iter().all(|page| page.is_null()));
            destroy_mutator(thread);
            destroy(heap);
        }
    }

    #[test]
    fn reset_clears_pending_bytes_for_large_allocations_without_a_cached_page() {
        unsafe {
            let heap = create(ignore);
            let thread = create_mutator(heap);
            let cache = &mut *thread;
            allocate(cache, MAX_SMALL + 8, false);
            assert_eq!(cache.pending, MAX_SMALL + 8);
            assert!(!cache.has_cached_pages);
            reset_mutator(cache);
            assert_eq!(cache.pending, 0);
            destroy_mutator(thread);
            destroy(heap);
        }
    }

    #[test]
    fn size_classes_are_aligned_and_do_not_overlap() {
        let mut previous = (0, 0);
        for size in size_of::<Run>()..=MAX_SMALL {
            let (class, stride) = size_class(size);
            assert!(class < EXTRA && stride >= size && stride % 8 == 0);
            assert!(class > previous.0 || (class, stride) == previous);
            previous = (class, stride);
        }
        assert_eq!(previous, (EXTRA - 1, MAX_SMALL));
        assert_eq!(size_class(MAX_SMALL + 8), (LARGE, MAX_SMALL + 8));
    }

    #[test]
    fn sweep_reuses_gaps_without_moving_survivors_or_exposing_stale_data() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            let sizes = [16, 24, 32, 88, 128, 136, 152, 376, 2048, 2056, 32768];
            let mut live = Slots::new();
            let mut seed = 42u32;
            for epoch in 0..20 {
                for id in 1..=512 {
                    seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
                    let size = sizes[seed as usize % sizes.len()];
                    let ptr = allocate(&mut *thread, size, false);
                    assert_eq!(ptr.addr() % 8, 0);
                    assert!(slice::from_raw_parts(ptr, size).iter().all(|b| *b == 0));
                    let value = epoch * 512 + id;
                    ptr.add(8).write_bytes(0xad, size - 8);
                    ptr.cast::<usize>().add(1).write(value);
                    assert!(live.insert(ptr, value).is_none());
                }
                assert_eq!(snapshot(heap, false), live);
                live.retain(|slot, value| {
                    let ptr = slot.cast::<*mut u8>();
                    assert!(ptr.read().is_null());
                    let marked = (*value + epoch) % 4 != 0;
                    if marked {
                        ptr.write(ptr.cast());
                    }
                    marked
                });
                reset_mutator(&mut *thread);
                collect(heap);
                assert_eq!(snapshot(heap, false), live);
            }
            clear(heap);
            assert_eq!(reserved_bytes(heap), 0);
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn only_exact_sizes_are_counted_without_a_callback() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            for size in [24, MAX_EXACT, 136, MAX_SMALL, MAX_SMALL + 8] {
                let ptr = allocate(&mut *thread, size, false);
                ptr.cast::<*mut u8>().write(ptr);
            }
            reset_mutator(&mut *thread);
            let batch = collect(heap);
            assert_eq!(batch.count, 3);
            assert_eq!(batch.bytes, 24 + MAX_EXACT + MAX_SMALL + 8);
            assert_eq!(snapshot(heap, false).len(), 5);
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn black_allocations_are_counted_once_in_all_size_classes() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            for size in [32, 136, MAX_SMALL + 8] {
                for link in [ptr::without_provenance_mut(1), crate::gc::ALLOCATED] {
                    let slot = allocate(&mut *thread, size, false);
                    slot.cast::<*mut u8>().write(link);
                }
            }
            reset_mutator(&mut *thread);
            let batch = collect(heap);
            assert_eq!(batch.count, 4); // 136 bytes uses the size callback.
            assert_eq!(batch.black_allocations, 3);
            assert_eq!(snapshot(heap, false).len(), 6);
            assert_eq!(collect(heap).black_allocations, 0);
            assert!(snapshot(heap, false).is_empty());
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn extra_data_is_separate_and_finalizer_links_are_not_marks() {
        fn retain_extra(slot: *mut u8, marked: bool) -> bool {
            !marked && unsafe { !slot.cast::<*mut u8>().read().is_null() }
        }
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            let _regular = allocate(&mut *thread, 40, false);
            let extra = allocate(&mut *thread, 40, true);
            extra.cast::<*mut u8>().write(extra);
            extra.cast::<usize>().add(1).write(42);
            reset_mutator(&mut *thread);
            collect(heap);
            sweep(heap, true, retain_extra, None);
            assert!(snapshot(heap, false).is_empty());
            assert_eq!(snapshot(heap, true), Slots::from([(extra, 42)]));
            assert_eq!(reserved_bytes(heap), PAGE_BYTES);
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn scheduler_reports_are_batched_and_rebased_after_collection() {
        static REPORTED: AtomicUsize = AtomicUsize::new(0);
        extern "C" fn notify(bytes: usize) {
            REPORTED.store(bytes, Ordering::Relaxed);
        }
        unsafe {
            let raw = create(notify);
            let heap = &*raw;
            let thread = create_mutator(heap);
            let first = allocate(&mut *thread, 32, false);
            first.cast::<*mut u8>().write(first);
            for _ in 1..REPORT_BYTES / 32 - 1 {
                allocate(&mut *thread, 32, false);
            }
            assert_eq!(REPORTED.load(Ordering::Relaxed), 0);
            allocate(&mut *thread, 32, false);
            assert_eq!(REPORTED.load(Ordering::Relaxed), REPORT_BYTES);
            reset_mutator(&mut *thread);
            collect(heap);
            allocate(&mut *thread, PAGE_BYTES, false);
            assert_eq!(REPORTED.load(Ordering::Relaxed), PAGE_BYTES + 32);
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn short_lived_mutators_share_slabs_and_trigger_the_scheduler() {
        static REPORTED: AtomicUsize = AtomicUsize::new(0);
        extern "C" fn notify(bytes: usize) {
            REPORTED.store(bytes, Ordering::Relaxed);
        }
        unsafe {
            let raw = create(notify);
            let heap = &*raw;
            for _ in 0..REPORT_BYTES / 32 {
                let thread = create_mutator(heap);
                allocate(&mut *thread, 32, false);
                destroy_mutator(thread);
            }
            assert_eq!(reserved_bytes(heap), PAGE_BYTES);
            assert_eq!(REPORTED.load(Ordering::Relaxed), REPORT_BYTES);
            assert_eq!(snapshot(heap, false).len(), REPORT_BYTES / 32);
            collect(heap);
            assert_eq!(reserved_bytes(heap), 0);
            let thread = create_mutator(heap);
            allocate(&mut *thread, 32, false);
            assert_eq!(reserved_bytes(heap), PAGE_BYTES);
            destroy_mutator(thread);
            destroy(raw);
        }
    }

    #[test]
    fn handoff_continues_a_partially_consumed_run_before_the_next_gap() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            let slots = [false, false, true, false, false, true].map(|marked| {
                let slot = allocate(&mut *thread, 32, false);
                if marked {
                    slot.cast::<*mut u8>().write(slot);
                }
                slot
            });
            reset_mutator(&mut *thread);
            collect(heap);
            assert_eq!(allocate(&mut *thread, 32, false), slots[0]);
            destroy_mutator(thread);
            let next = create_mutator(heap);
            assert_eq!(allocate(&mut *next, 32, false), slots[1]);
            assert_eq!(allocate(&mut *next, 32, false), slots[3]);
            assert_eq!(snapshot(heap, false).len(), 5);
            destroy_mutator(next);
            destroy(raw);
        }
    }

    #[test]
    fn mutators_can_reuse_swept_slots_before_sweep_finishes() {
        use self::std::sync::Barrier;

        extern "C" fn pause(context: *mut c_void, _: *mut u8, marked: bool) -> bool {
            // The one dead object is on the last page. Hold the collector
            // there until a mutator uses the first page and adds fresh ones.
            if !marked {
                let barrier = unsafe { &*context.cast::<Barrier>() };
                barrier.wait();
                barrier.wait();
            }
            marked
        }

        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let owner = create_mutator(heap);
            allocate(&mut *owner, PAGE_BYTES, false);
            let first = allocate(&mut *owner, 32, false);
            first.cast::<*mut u8>().write(first);
            allocate(&mut *owner, 40, true);
            reset_mutator(&mut *owner);
            prepare(heap);

            let barrier = Barrier::new(2);
            let reused = thread::scope(|scope| {
                let worker = scope.spawn(|| {
                    barrier.wait();
                    let thread = create_mutator(heap);
                    let reused = allocate(&mut *thread, 32, false);
                    allocate(&mut *thread, PAGE_BYTES, false);
                    allocate(&mut *thread, 40, true);
                    destroy_mutator(thread);
                    barrier.wait();
                    reused.addr()
                });
                sweep(
                    heap,
                    false,
                    |slot, marked| pause((&raw const barrier).cast_mut().cast(), slot, marked),
                    None,
                );
                worker.join().unwrap()
            });
            sweep(heap, true, keep_marked, None);
            assert_eq!(reused, first.add(32).addr());
            assert_eq!(snapshot(heap, false).len(), 3);
            assert_eq!(snapshot(heap, true).len(), 1);
            assert_eq!(reserved_bytes(heap), 3 * PAGE_BYTES + size_of::<Page>());
            assert_eq!(heap.allocated.load(Ordering::Relaxed), PAGE_BYTES + 64);
            assert_eq!(heap.deferred.load(Ordering::Relaxed), 40);
            assert_eq!(allocate(&mut *owner, 32, false), first.add(64));
            destroy_mutator(owner);
            destroy(raw);
        }
    }

    #[test]
    fn concurrent_sweep_preserves_new_pages_and_detaching_mutators() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            for epoch in 0..8 {
                prepare(heap);
                thread::scope(|scope| {
                    for worker in 0..4 {
                        scope.spawn(move || {
                            for batch in 0..32 {
                                let thread = create_mutator(heap);
                                for i in 0..64 {
                                    let id = (epoch * 4 + worker) * 2048 + batch * 64 + i;
                                    let slot = allocate(&mut *thread, 128, false);
                                    slot.cast::<usize>().add(1).write(id);
                                }
                                destroy_mutator(thread);
                            }
                        });
                    }
                    sweep(heap, false, keep_marked, None);
                    sweep(heap, true, keep_marked, None);
                });
                let objects = snapshot(heap, false);
                let mut ids = Vec::new();
                for (slot, id) in objects {
                    let mark = &*slot.cast::<AtomicPtr<u8>>();
                    assert!(mark.load(Ordering::Relaxed).is_null());
                    if id >= epoch * 8192 && id % 2 == 0 {
                        mark.store(slot, Ordering::Relaxed);
                    }
                    ids.push(id);
                }
                ids.sort_unstable();
                let start = epoch * 8192;
                let old = (start.saturating_sub(8192)..start).step_by(2);
                assert!(ids.into_iter().eq(old.chain(start..start + 8192)));
            }
            destroy(raw);
        }
    }

    #[test]
    fn clear_reclaims_both_detached_and_fresh_pages() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            for round in 0..2 {
                let thread = create_mutator(heap);
                allocate(&mut *thread, 32, false);
                allocate(&mut *thread, 40, true);
                destroy_mutator(thread);
                if round == 0 {
                    prepare(heap);
                }
            }
            assert_eq!(snapshot(heap, false).len(), 2);
            assert_eq!(snapshot(heap, true).len(), 2);
            clear(heap);
            assert_eq!(reserved_bytes(heap), 0);
            assert!(snapshot(heap, false).is_empty());
            assert!(snapshot(heap, true).is_empty());
            destroy(raw);
        }
    }

    #[test]
    fn threads_can_detach_and_reuse_each_others_pages() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            for epoch in 0..8 {
                thread::scope(|scope| {
                    for worker in 0..4 {
                        scope.spawn(move || {
                            for start in (0..1024).step_by(16) {
                                let thread = create_mutator(heap);
                                for id in start..start + 16 {
                                    let slot = allocate(&mut *thread, 32, false);
                                    if id % 2 == 0 {
                                        slot.cast::<*mut u8>().write(slot);
                                    }
                                    slot.cast::<usize>().add(1).write(worker * 1024 + id);
                                }
                                destroy_mutator(thread);
                            }
                        });
                    }
                });
                assert_eq!(
                    snapshot(heap, false).len(),
                    if epoch == 0 { 4096 } else { 6144 }
                );
                collect(heap);
                let mut ids = snapshot(heap, false).into_values().collect::<Vec<_>>();
                ids.sort_unstable();
                assert!(ids.into_iter().eq((0..4096).step_by(2)));
                assert_eq!(heap.allocated.load(Ordering::Relaxed), 2048 * 32);
            }
            destroy(raw);
        }
    }
}
