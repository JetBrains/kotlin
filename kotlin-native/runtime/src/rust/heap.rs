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
#[cfg(test)]
pub(crate) mod properties;
pub(crate) mod sweep;

use core::ffi::c_void;
use core::mem::size_of;
use core::ptr::{self, null_mut};
use core::sync::atomic::{AtomicPtr, AtomicUsize, Ordering};

extern "C" {
    fn malloc(size: usize) -> *mut u8;
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
    fn abort() -> !;
}

const PAGE_BYTES: usize = 16 * 1024;
const REPORT_BYTES: usize = 8 * 1024;
const MAX_EXACT: usize = 128;
const MAX_SMALL: usize = 2048;
const EXTRA: usize = FIRST_ROUNDED + ROUNDED_SIZES.len();
// Group large objects by payload size. A power-of-two array and its
// collector word and header fit in the same class. Larger allocations
// still use a single exact-sized page.
const FIRST_SLAB: usize = EXTRA + 1;
const OVERHEAD: usize = size_of::<crate::ArrayHeader>() + size_of::<usize>();
const MAX_SLAB: usize = 64 * 1024 + OVERHEAD;
const CLASSES: usize = FIRST_SLAB + 21;
// Bounds per sweep for empty slabs and the prefix eligible for background
// zeroing. Live, partially filled slabs are never evicted or moved.
const SPARE_BYTES: usize = 16 * 1024 * 1024;
const PRECLEAR_BYTES: usize = 6 * 1024 * 1024;
const DEDICATED: usize = CLASSES;
const _: () = assert!(OVERHEAD == 24 && DEDICATED <= u8::MAX as usize);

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
    class: u8,
    // Fresh slabs and recycled slots that were not cleared by the
    // sweeper require zeroing just the bytes of each new object.
    clear_slot: bool,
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

// Keep the existing four classes per doubling and add exact fits for
// arrays with power-of-two payloads. The header and GC word otherwise
// push e.g. a 512-byte buffer from 512 to 640 bytes instead of 536.
const FIRST_ROUNDED: usize = MAX_EXACT / 8;
const ROUNDED_SIZES: &[usize] = &[
    128 + OVERHEAD,
    160,
    192,
    224,
    256,
    256 + OVERHEAD,
    320,
    384,
    448,
    512,
    512 + OVERHEAD,
    640,
    768,
    896,
    1024,
    1024 + OVERHEAD,
    1280,
    1536,
    1792,
    2048,
];

// One halfword per word-sized request. The low six bits hold the class
// and the remaining bits the capacity in words. Short strings and
// objects use the exact classes directly without accessing this table.
const ROUNDED_LOOKUP: [u16; (MAX_SMALL - MAX_EXACT) / 8] = {
    let mut entries = [0; (MAX_SMALL - MAX_EXACT) / 8];
    let mut i = 0;
    let mut k = 0;
    while i < entries.len() {
        let bytes = MAX_EXACT + (i + 1) * 8;
        if bytes > ROUNDED_SIZES[k] {
            k += 1;
        }
        let stride = ROUNDED_SIZES[k];
        let class = FIRST_ROUNDED + k;
        assert!(stride >= bytes && stride % 8 == 0);
        assert!(stride <= (u16::MAX as usize >> 3) && class < 64);
        entries[i] = ((stride << 3) | class) as u16;
        i += 1;
    }
    entries
};

#[inline(always)]
fn small_class(bytes: usize) -> (usize, usize) {
    if bytes <= MAX_EXACT {
        let class = (bytes - 1) / 8;
        (class, (class + 1) * 8)
    } else {
        let pair = ROUNDED_LOOKUP[(bytes - MAX_EXACT - 1) / 8] as usize;
        (pair & 63, (pair >> 3) & !7)
    }
}

// Four bins per doubling, from 2 KiB to 64 KiB plus array overhead.
// A caller can request any word-aligned size in this range. The stride
// is a capacity, so the sweeper still reads the actual size for GC stats.
#[inline]
fn slab_class(bytes: usize) -> (usize, usize) {
    // The first possible payload is 2048 + 8 - OVERHEAD, so the first
    // pair is (shift 8, bucket 7). The last is (shift 13, bucket 7).
    let n = bytes - OVERHEAD - 1;
    let shift = (usize::BITS - 3 - n.leading_zeros()) as usize;
    let bucket = n >> shift;
    (
        FIRST_SLAB + (shift - 8) * 4 + bucket - 7,
        ((bucket + 1) << shift) + OVERHEAD,
    )
}

#[inline]
fn page_bytes(class: usize, stride: usize) -> usize {
    if class < FIRST_SLAB {
        PAGE_BYTES
    } else if class == DEDICATED {
        size_of::<Page>() + stride
    } else {
        // Fit at least four objects and use the whole last 16 KiB block.
        (size_of::<Page>() + 4 * stride + PAGE_BYTES - 1) & !(PAGE_BYTES - 1)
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
    // A report can empty the byte counter while pages remain cached.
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
    // There is no Rust panic runtime for division by zero in this bitcode.
    if stride == 0 {
        abort();
    }
    let bytes = page_bytes(class, stride);
    // Large slabs are initialized one allocation at a time. Avoid zeroing
    // unused slots or asking libc to clear an entire slab on the first hit.
    let page = if (FIRST_SLAB..DEDICATED).contains(&class) {
        let page = malloc(bytes);
        if page.is_null() {
            abort();
        }
        page
    } else {
        zeroed(bytes)
    }
    .cast::<Page>();
    let start = page.add(1).cast::<u8>();
    let limit = start.add((bytes - header) / stride * stride);
    page.write(Page {
        cursor: start,
        run: Run {
            end: limit,
            next: null_mut(),
        },
        limit,
        stride,
        class: class as u8,
        clear_slot: (FIRST_SLAB..DEDICATED).contains(&class),
        next: null_mut(),
        next_ready: null_mut(),
    });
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
    if class == DEDICATED {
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
        // Small slots are cleared together. A large slab may have a long
        // run and must not charge all its initialization to the first user.
        let next = (*page).run.next;
        let start = next.cast::<u8>();
        (*page).cursor = start;
        (*page).run = next.read();
        if class < FIRST_SLAB {
            ptr::write_bytes(start, 0, (*page).run.end.offset_from_unsigned(start));
        }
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

// Do not inline the large size calculation into ordinary object allocation.
#[inline(never)]
unsafe fn allocate_large(mutator: &mut Mutator, bytes: usize) -> *mut u8 {
    let (class, stride) = if bytes <= MAX_SLAB {
        slab_class(bytes)
    } else {
        (DEDICATED, bytes)
    };
    allocate_in_class::<true>(mutator, class, stride, bytes)
}

#[inline(always)]
unsafe fn allocate_in_class<const LARGE_PATH: bool>(
    mutator: &mut Mutator,
    class: usize,
    stride: usize,
    bytes: usize,
) -> *mut u8 {
    let page = if LARGE_PATH && class == DEDICATED {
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
    if LARGE_PATH && (*page).clear_slot {
        ptr::write_bytes(result, 0, bytes);
    }
    // Charge occupied capacity, as for small pages and post-sweep live
    // accounting. Public GC statistics use the actual object sizes.
    mutator.pending += stride;
    if mutator.pending >= REPORT_BYTES {
        report(&*mutator.heap, &mut mutator.pending);
    }
    result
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
    } else if bytes <= MAX_SMALL {
        small_class(bytes)
    } else {
        return allocate_large(mutator, bytes);
    };
    allocate_in_class::<false>(mutator, class, stride, bytes)
}

// Visit all occupied slots in ascending order, skipping entire free runs.
// The callback may overwrite dead slots already visited, including old free
// runs, because the iterator has read their successors.
unsafe fn for_each_slot(page: *mut Page, mut visit: impl FnMut(*mut u8)) {
    let mut slot = page.add(1).cast::<u8>();
    let mut cursor = (*page).cursor;
    let mut run = (*page).run;
    let limit = (*page).limit;
    let stride = (*page).stride;
    loop {
        // Between free runs the cursor is the only bound we need to test.
        while slot < cursor {
            visit(slot);
            slot = slot.add(stride);
        }
        if slot == limit {
            return;
        }
        slot = run.end;
        if run.next.is_null() {
            cursor = limit;
        } else {
            cursor = run.next.cast();
            run = run.next.read();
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
    let class = (*page).class as usize;
    let exact = batch.is_some() && (class < MAX_EXACT / 8 || class == DEDICATED);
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
    let mut budget = SPARE_BYTES;
    while !current.is_null() {
        let page = current;
        current = (*page).next;
        let bytes = sweep_page(page, extra, &mut retain, batch.as_deref_mut());
        let class = (*page).class as usize;
        let mut available = !(*page).run.next.is_null();
        if bytes == 0 {
            let capacity = page_bytes(class, (*page).stride);
            let start = page.add(1).cast::<u8>();
            // Offer a bounded set of entirely empty slabs to any mutator.
            // If nobody allocates from a spare before the next collection
            // its cursor is still at the start and we return it to libc.
            let unused = (*page).cursor == start && (*page).run.end == (*page).limit;
            if !(FIRST_SLAB..DEDICATED).contains(&class) || capacity > budget || unused {
                released += capacity;
                free(page.cast());
                continue;
            }
            // Bound speculative clearing within concurrent sweep. Never
            // pre-fault the untouched tail of an underfilled slab.
            let filled = (*page).cursor == (*page).run.end && !available;
            let clear = filled && budget >= SPARE_BYTES - PRECLEAR_BYTES + capacity;
            if clear {
                ptr::write_bytes(start, 0, (*page).limit.offset_from_unsigned(start));
            }
            (*page).clear_slot = !clear;
            budget -= capacity;
            (*page).cursor = start;
            (*page).run = Run {
                end: (*page).limit,
                next: null_mut(),
            };
            available = true;
        } else if (FIRST_SLAB..DEDICATED).contains(&class) {
            (*page).clear_slot = true;
        }
        live += bytes;
        tail.write(page);
        tail = &raw mut (*page).next;
        if available {
            // After publication a mutator may immediately own all slot and
            // cursor data. Only the independent heap-list link remains ours.
            let head = heap.ready.get_unchecked(class);
            publish(head, page, &raw mut (*page).next_ready);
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
            assert!(!cache.pages[small_class(32).0].is_null());
            reset_mutator(cache);
            assert!(!cache.has_cached_pages);
            assert!(cache.pages.iter().all(|page| page.is_null()));
            destroy_mutator(thread);
            destroy(heap);
        }
    }

    #[test]
    fn reset_clears_pending_bytes_for_partial_large_slabs() {
        unsafe {
            let heap = create(ignore);
            let thread = create_mutator(heap);
            let cache = &mut *thread;
            allocate(cache, MAX_SMALL + 8, false);
            assert_eq!(cache.pending, slab_class(MAX_SMALL + 8).1);
            assert!(cache.has_cached_pages);
            reset_mutator(cache);
            assert_eq!(cache.pending, 0);
            assert!(!cache.has_cached_pages);
            allocate(cache, MAX_SLAB + 8, false);
            assert!(!cache.has_cached_pages);
            destroy_mutator(thread);
            destroy(heap);
        }
    }

    #[test]
    fn size_classes_are_aligned_and_do_not_overlap() {
        let mut previous = (0, 0);
        for size in size_of::<Run>()..=MAX_SMALL {
            let (class, stride) = small_class(size);
            assert!(class < EXTRA && stride >= size && stride % 8 == 0);
            assert!(class > previous.0 || (class, stride) == previous);
            previous = (class, stride);
        }
        assert_eq!(previous, (EXTRA - 1, MAX_SMALL));
    }

    #[test]
    fn rounded_lookup_keeps_old_classes_and_fits_power_of_two_payloads() {
        // Check the packed lookup at every byte, including both ends of
        // every bin. Derive the expected capacity independently of ROUNDED_SIZES.
        for bytes in MAX_EXACT + 1..=MAX_SMALL {
            let shift = usize::BITS - 3 - (bytes - 1).leading_zeros();
            let step = 1 << shift;
            let old = bytes.next_multiple_of(step);
            let array = (bytes - OVERHEAD).next_power_of_two() + OVERHEAD;
            let (class, stride) = small_class(bytes);
            assert_eq!(stride, old.min(array));
            assert_eq!(ROUNDED_SIZES[class - FIRST_ROUNDED], stride);
        }
    }

    #[test]
    fn exact_and_rounded_allocations_visit_only_occupied_slots_across_sweeps() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let mut mutator = Mutator::new(heap);
            let mut live = Slots::new();
            for bytes in (size_of::<Run>()..=MAX_SMALL).step_by(8) {
                let slot = allocate(&mut mutator, bytes, false);
                let (class, stride) = small_class(bytes);
                let page = mutator.pages[class];
                assert!(!page.is_null());
                assert_eq!((*page).cursor, slot.add(stride));
                slot.cast::<usize>().add(1).write(bytes);
                live.insert(slot, bytes);
            }
            assert_eq!(snapshot(heap, false), live);

            // Leave holes at both ends and inside the rounded pages.
            // Coalescing on a second pass overwrites the old free runs.
            for mask in [8, 24] {
                live.retain(|slot, bytes| {
                    if *bytes & mask != 0 {
                        return false;
                    }
                    slot.cast::<*mut u8>().write(*slot);
                    true
                });
                reset_mutator(&mut mutator);
                collect(heap);
                assert_eq!(snapshot(heap, false), live);
            }
            collect(heap);
            assert_eq!(reserved_bytes(heap), 0);
            destroy(raw);
        }
    }

    #[test]
    fn large_classes_cover_all_word_aligned_requests_and_preserve_array_boundaries() {
        let mut last = (FIRST_SLAB, MAX_SMALL + OVERHEAD);
        for size in (MAX_SMALL + 8..=MAX_SLAB).step_by(8) {
            let (class, stride) = slab_class(size);
            assert!((FIRST_SLAB..DEDICATED).contains(&class));
            assert!(stride >= size && stride % 8 == 0);
            assert!(last == (class, stride) || (class == last.0 + 1 && stride > last.1));
            let bytes = page_bytes(class, stride);
            assert_eq!(bytes % PAGE_BYTES, 0);
            assert!(bytes >= 4 * stride + size_of::<Page>());
            if (size - OVERHEAD).is_power_of_two() {
                assert_eq!(stride, size);
            }
            last = (class, stride);
        }
        assert_eq!(last, (DEDICATED - 1, MAX_SLAB));
    }

    #[test]
    fn recycled_large_slots_erase_every_byte_of_a_larger_successor() {
        let raw = unsafe { create(ignore) };
        let heap = unsafe { &*raw };
        let size = 8 * 1024 + OVERHEAD;
        let (class, stride) = slab_class(size);
        unsafe {
            let mut first = Mutator::new(heap);
            let start = allocate(&mut first, size, false);
            start.add(8).write_bytes(0xad, size - 8);
            let live = allocate(&mut first, size - 16, false);
            live.cast::<*mut u8>().write(live);
            live.cast::<usize>().add(1).write(71);
            reset_mutator(&mut first);
            collect(heap);
            assert_eq!(snapshot(heap, false), Slots::from([(live, 71)]));
            let reserved = page_bytes(class, stride);
            assert_eq!(reserved_bytes(heap), reserved);

            // The first free run has exactly one slot. Write a smaller
            // object there from a second thread before reclaiming the slab.
            thread::scope(|scope| {
                let owner = scope.spawn(|| {
                    let mut next = Mutator::new(heap);
                    let reused = allocate(&mut next, size - 16, false);
                    assert!(slice::from_raw_parts(reused, size - 16)
                        .iter()
                        .all(|&b| b == 0));
                    reused.add(8).write_bytes(0xba, size - 24);
                    handoff_mutator(&next);
                    reused.addr()
                });
                assert_eq!(owner.join().unwrap(), start.addr());
            });
            assert_eq!(live.cast::<usize>().add(1).read(), 71);
            collect(heap);
            assert!(snapshot(heap, false).is_empty());
            assert_eq!(reserved_bytes(heap), reserved);
            let reused = allocate(&mut first, size, false);
            assert_eq!(reused, start);
            assert!(slice::from_raw_parts(reused, size).iter().all(|&b| b == 0));
            reset_mutator(&mut first);
            collect(heap);
            assert!(snapshot(heap, false).is_empty());
            collect(heap);
            assert_eq!(reserved_bytes(heap), 0);
            destroy(raw);
        }
    }

    #[test]
    fn empty_slabs_are_bounded_and_expire_even_after_a_fully_live_epoch() {
        let raw = unsafe { create(ignore) };
        let heap = unsafe { &*raw };
        let (class, stride) = slab_class(MAX_SLAB);
        let capacity = page_bytes(class, stride);
        let slabs = SPARE_BYTES / capacity;
        let slots = (capacity - size_of::<Page>()) / stride;
        unsafe {
            let mut owner = Mutator::new(heap);
            for _ in 0..(slabs + 1) * slots {
                let ptr = allocate(&mut owner, MAX_SLAB, false);
                ptr.cast::<*mut u8>().write(ptr);
                ptr.add(8).write_bytes(0xad, MAX_SLAB - 8);
            }
            reset_mutator(&mut owner);
            collect(heap);
            assert_eq!(reserved_bytes(heap), (slabs + 1) * capacity);
            assert!(heap.ready[class].load(Ordering::Relaxed).is_null());
            collect(heap);
            assert_eq!(reserved_bytes(heap), slabs * capacity);
            assert_eq!(heap.allocated.load(Ordering::Relaxed), 0);
            assert!(snapshot(heap, false).is_empty());

            let mut page = heap.ready[class].load(Ordering::Acquire);
            let mut cleared = 0;
            while !page.is_null() {
                if !(*page).clear_slot {
                    cleared += capacity;
                    let first = page.add(1).cast::<u8>();
                    assert!(slice::from_raw_parts(first, slots * stride)
                        .iter()
                        .all(|&b| b == 0));
                }
                page = (*page).next_ready;
            }
            assert_eq!(cleared, PRECLEAR_BYTES / capacity * capacity);

            // Consume a whole spare and leave the rest untouched.
            for _ in 0..slots {
                let ptr = allocate(&mut owner, MAX_SLAB, false);
                assert!(slice::from_raw_parts(ptr, MAX_SLAB).iter().all(|&b| b == 0));
            }
            reset_mutator(&mut owner);
            collect(heap);
            assert_eq!(reserved_bytes(heap), capacity);

            // Once it has a survivor, the precleared slab needs per-slot
            // clearing again, including the free-list link in the GC word.
            let dirty = allocate(&mut owner, MAX_SLAB, false);
            assert!(!(*owner.pages[class]).clear_slot);
            dirty.add(8).write_bytes(0xad, MAX_SLAB - 8);
            let live = allocate(&mut owner, MAX_SLAB, false);
            live.cast::<*mut u8>().write(live);
            reset_mutator(&mut owner);
            collect(heap);
            let reused = allocate(&mut owner, MAX_SLAB, false);
            assert_eq!(reused, dirty);
            assert!(slice::from_raw_parts(reused, MAX_SLAB)
                .iter()
                .all(|&b| b == 0));
            reset_mutator(&mut owner);
            collect(heap);
            collect(heap);
            assert_eq!(reserved_bytes(heap), 0);
            destroy(raw);
        }
    }

    #[test]
    fn a_worker_can_claim_an_empty_slab_during_sweep() {
        use self::std::sync::Barrier;
        let raw = unsafe { create(ignore) };
        let heap = unsafe { &*raw };
        let size = MAX_SLAB;
        unsafe {
            let mut owner = Mutator::new(heap);
            let last = allocate(&mut owner, 16, false);
            let dirty = allocate(&mut owner, size, false);
            dirty.add(8).write_bytes(0x7f, size - 8);
            let capacity = reserved_bytes(heap);
            reset_mutator(&mut owner);
            prepare(heap);

            let barrier = Barrier::new(2);
            let (reused, clean) = thread::scope(|scope| {
                let worker = scope.spawn(|| {
                    let mut worker = Mutator::new(heap);
                    barrier.wait();
                    let ptr = allocate(&mut worker, size, false);
                    let clean = slice::from_raw_parts(ptr, size).iter().all(|&b| b == 0);
                    ptr.cast::<usize>().add(1).write(71);
                    handoff_mutator(&worker);
                    barrier.wait();
                    (ptr.addr(), clean)
                });
                sweep(
                    heap,
                    false,
                    |slot, _| {
                        if slot == last {
                            barrier.wait();
                            barrier.wait();
                        }
                        false
                    },
                    None,
                );
                worker.join().unwrap()
            });
            assert_eq!(reused, dirty.addr());
            assert!(clean);
            assert_eq!(snapshot(heap, false), Slots::from([(dirty, 71)]));
            assert_eq!(reserved_bytes(heap), capacity - PAGE_BYTES);
            assert_eq!(heap.allocated.load(Ordering::Relaxed), size);
            assert_eq!(allocate(&mut owner, size, false), dirty.add(size));
            reset_mutator(&mut owner);
            destroy(raw);
        }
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
            for size in [24, MAX_EXACT, 136, MAX_SMALL, MAX_SMALL + 8, MAX_SLAB + 8] {
                let ptr = allocate(&mut *thread, size, false);
                ptr.cast::<*mut u8>().write(ptr);
            }
            reset_mutator(&mut *thread);
            let batch = collect(heap);
            assert_eq!(batch.count, 3);
            assert_eq!(batch.bytes, 24 + MAX_EXACT + MAX_SLAB + 8);
            assert_eq!(snapshot(heap, false).len(), 6);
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
            for size in [32, 136, MAX_SMALL + 8, MAX_SLAB + 8] {
                for link in [ptr::without_provenance_mut(1), crate::gc::ALLOCATED] {
                    let slot = allocate(&mut *thread, size, false);
                    slot.cast::<*mut u8>().write(link);
                }
            }
            reset_mutator(&mut *thread);
            let batch = collect(heap);
            assert_eq!(batch.count, 4); // Both rounded classes use the size callback.
            assert_eq!(batch.black_allocations, 4);
            assert_eq!(snapshot(heap, false).len(), 8);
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
            // The scheduler tracks occupied capacity, including the
            // padding of a rounded slot on both sides of a collection.
            let slab = allocate(&mut *thread, PAGE_BYTES, false);
            let stride = slab_class(PAGE_BYTES).1;
            assert_eq!(REPORTED.load(Ordering::Relaxed), stride + 32);
            slab.cast::<*mut u8>().write(slab);
            reset_mutator(&mut *thread);
            collect(heap);
            assert_eq!(heap.allocated.load(Ordering::Relaxed), stride);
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
            allocate(&mut *owner, MAX_SLAB + 8, false);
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
                    allocate(&mut *thread, MAX_SLAB + 8, false);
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
            assert_eq!(
                reserved_bytes(heap),
                2 * PAGE_BYTES + size_of::<Page>() + MAX_SLAB + 8
            );
            assert_eq!(heap.allocated.load(Ordering::Relaxed), MAX_SLAB + 8 + 64);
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
                    let workers = [0, 1, 2, 3].map(|worker| {
                        scope.spawn(move || {
                            for batch in 0..32 {
                                let thread = create_mutator(heap);
                                for i in 0..64 {
                                    let id = (epoch * 4 + worker) * 2048 + batch * 64 + i;
                                    let size = if i % 16 == 0 { MAX_SMALL + 8 } else { 128 };
                                    let slot = allocate(&mut *thread, size, false);
                                    slot.cast::<usize>().add(1).write(id);
                                }
                                destroy_mutator(thread);
                            }
                        })
                    });
                    sweep(heap, false, keep_marked, None);
                    sweep(heap, true, keep_marked, None);
                    // Explicit joins also expose completion to sanitizers
                    // when the standard library itself is uninstrumented.
                    for worker in workers {
                        worker.join().unwrap();
                    }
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
                    let workers = [0, 1, 2, 3].map(|worker| {
                        scope.spawn(move || {
                            for start in (0..1024).step_by(16) {
                                let thread = create_mutator(heap);
                                for id in start..start + 16 {
                                    let size = if id % 8 == 0 { 8192 } else { 32 };
                                    let slot = allocate(&mut *thread, size, false);
                                    if id % 2 == 0 {
                                        slot.cast::<*mut u8>().write(slot);
                                    }
                                    slot.cast::<usize>().add(1).write(worker * 1024 + id);
                                }
                                destroy_mutator(thread);
                            }
                        })
                    });
                    for worker in workers {
                        worker.join().unwrap();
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
                assert_eq!(
                    heap.allocated.load(Ordering::Relaxed),
                    1536 * 32 + 512 * slab_class(8192).1
                );
            }
            destroy(raw);
        }
    }
}
