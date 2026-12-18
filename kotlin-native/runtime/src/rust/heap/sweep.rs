/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Sweep Kotlin objects before their metadata. The marker has stopped and
//! no mutator can access a dead object, but the previous epoch's finalizer
//! can still own its body. Queue links are private until both sweeps finish.

use super::finalizers::{Queue, Queues};
use super::{Heap, KeptStats};
use crate::{ArrayHeader, KRef, TypeInfo};
use core::mem::size_of;
use core::ptr;
use core::sync::atomic::{AtomicPtr, AtomicU32, Ordering::*};

// Checked against ExtraObjectData.hpp and AllocatorImpl.cpp. An optional
// Objective-C slot precedes the last field, so use the target's actual size.
const WORD: usize = size_of::<KRef>();
const IN_QUEUE: u32 = 1 << 2;
const SWEEPABLE: u32 = 1 << 3;
pub(crate) const RELEASE_ON_MAIN: u32 = 1 << 4;
const FINALIZED: u32 = 1 << 5;
const HAS_FINALIZER: i32 = 1 << 6;

#[cfg(not(test))]
extern "C" {
    static Kotlin_Rust_extraSize: usize;
    static Kotlin_runtimeAssertsMode: i32;
    fn Kotlin_Rust_invalidExtraCell(meta: KRef, weak: KRef, associated: KRef);
}

#[cfg(test)]
const EXTRA_SIZE: usize = 32;

#[inline(always)]
fn extra_size() -> usize {
    #[cfg(test)]
    return EXTRA_SIZE;
    #[cfg(not(test))]
    unsafe {
        Kotlin_Rust_extraSize
    }
}

#[inline(always)]
pub(crate) unsafe fn flags<'a>(meta: KRef) -> &'a AtomicU32 {
    &*meta.add(WORD).cast()
}

#[inline(always)]
unsafe fn weak_or_base<'a>(meta: KRef) -> &'a AtomicPtr<u8> {
    &*meta.add(extra_size() - WORD).cast()
}

// The low bit distinguishes a weak wrapper from a direct back pointer.
// Reading the latter as a wrapper would accidentally keep the referent alive.
#[inline]
pub(crate) unsafe fn weak_wrapper(meta: KRef) -> KRef {
    let edge = weak_or_base(meta).load(Acquire);
    if edge.addr() & 1 == 0 {
        ptr::null_mut()
    } else {
        edge.map_addr(|address| address & !1)
    }
}

// A cell stays pinned while in its queue. A retained body has a direct
// back pointer, even if a weak wrapper once occupied that slot. Publication
// below is the final access: another sweep can immediately recycle the cell.
pub(super) unsafe fn finalize(cell: KRef) {
    let meta = cell.add(WORD);
    let object = weak_or_base(meta).load(Acquire);
    #[cfg(not(test))]
    {
        if !object.is_null() {
            super::hooks::run(object, meta.cast::<*const TypeInfo>().read());
        }
        #[cfg(target_vendor = "apple")]
        crate::interop::apple::release_associated(meta);
    }
    flags(meta).fetch_or(
        if object.is_null() {
            SWEEPABLE
        } else {
            FINALIZED
        },
        Release,
    );
}

#[derive(Default)]
pub(crate) struct SweepStats {
    pub(crate) kept: u64,
    pub(crate) bytes: usize,
    pub(crate) swept: u64,
    pub(crate) extra_marks: u64,
    regular: Queue,
    main: Queue,
}

impl SweepStats {
    pub(crate) fn into_queues(self) -> Queues {
        Queues {
            regular: self.regular,
            main: self.main,
        }
    }

    // Called only for an unmarked heap object with installed metadata.
    unsafe fn retain(
        &mut self,
        object: KRef,
        meta: KRef,
        info: *const TypeInfo,
        on_main: bool,
    ) -> bool {
        let state = flags(meta);
        let bits = state.load(Acquire);
        if bits & IN_QUEUE == 0 {
            state.fetch_or(IN_QUEUE, Relaxed);
            // ExtraObjectCell's first word doubles as the intrusive link.
            // No finalizer can see it before the scheduler takes the lists.
            let cell = meta.sub(WORD);
            let queue = if on_main && bits & RELEASE_ON_MAIN != 0 {
                &mut self.main
            } else {
                &mut self.regular
            };
            queue.push(cell);
            if (*info).flags & HAS_FINALIZER != 0 {
                // A cleaner or weak wrapper needs its body. The object itself
                // is known, so avoid following a possibly dead weak wrapper.
                weak_or_base(meta).store(object, Release);
                return true;
            }
        } else if bits & FINALIZED == 0 {
            // The finalizer's last access publishes FINALIZED.
            return true;
        }

        // Metadata-only cleanup can run after the body has been recycled.
        weak_or_base(meta).store(ptr::null_mut(), Release);
        (*object.cast::<AtomicPtr<u8>>()).store(info.cast_mut().cast(), Release);
        if bits & FINALIZED != 0 {
            state.fetch_or(SWEEPABLE, Release);
        }
        false
    }

    // Exact-size live slots are already accounted for by sweep_page. Other
    // survivors need the real descriptor size for the scheduler's live bytes.
    #[inline]
    unsafe fn visit(&mut self, slot: KRef, marked: bool, on_main: bool) -> bool {
        let object = slot.add(WORD);
        let meta = (*object.cast::<AtomicPtr<u8>>()).load(Acquire);
        let info = meta.cast::<*const TypeInfo>().read();
        if !marked {
            if meta.cast_const() == info.cast() || !self.retain(object, meta, info, on_main) {
                self.swept += 1;
                return false;
            }
            self.extra_marks += 1;
        }
        self.kept += 1;
        self.bytes += allocated_size(object, (*info).instance_size);
        true
    }
}

// Mirror HeapObject and HeapArray descriptors including the mark word and
// padding. A negative instance size encodes the array element width.
#[inline]
unsafe fn allocated_size(object: KRef, size: i32) -> usize {
    let payload = if size < 0 {
        let width = size.unsigned_abs() as usize;
        let header = (size_of::<ArrayHeader>() + width - 1) & !(width - 1);
        header + width * (*object.cast::<ArrayHeader>()).count as usize
    } else {
        size as usize
    };
    WORD + ((payload + WORD - 1) & !(WORD - 1))
}

pub(crate) unsafe fn sweep_heap(heap: &Heap, on_main: bool) -> SweepStats {
    let mut result = SweepStats::default();
    let mut batch = KeptStats::default();
    super::sweep(
        heap,
        false,
        |slot, marked| result.visit(slot, marked, on_main),
        Some(&mut batch),
    );
    result.kept += batch.count;
    result.bytes += batch.bytes;
    result.extra_marks += batch.black_allocations;
    result
}

// The C++ metadata is trivially destructible. In checked builds, preserve
// its logical destructor invariants before the allocator reuses the cell.
// An unattached cell can still contain an untagged base pointer.
#[cfg(not(test))]
#[inline]
unsafe fn check_extra(meta: KRef) {
    if Kotlin_runtimeAssertsMode != 0 {
        let weak = weak_wrapper(meta);
        let associated = if extra_size() == 4 * WORD {
            (*meta.add(2 * WORD).cast::<AtomicPtr<u8>>()).load(Relaxed)
        } else {
            ptr::null_mut()
        };
        if !weak.is_null() || !associated.is_null() {
            Kotlin_Rust_invalidExtraCell(meta, weak, associated);
        }
    }
}

// Only after ordinary sweep can an extra cell lose its last owner.
pub(crate) unsafe fn sweep_extra(heap: &Heap) -> SweepStats {
    let mut result = SweepStats::default();
    super::sweep(
        heap,
        true,
        |cell, _| {
            if flags(cell.add(WORD)).load(Acquire) & SWEEPABLE != 0 {
                #[cfg(not(test))]
                check_extra(cell.add(WORD));
                result.swept += 1;
                return false;
            }
            result.kept += 1;
            true
        },
        None,
    );
    result.bytes = result.kept as usize * extra_size();
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::heap::{allocate, create, create_mutator, destroy, destroy_mutator, prepare};

    extern "C" fn ignore(_: usize) {}

    fn info(size: i32) -> TypeInfo {
        let mut info: TypeInfo = unsafe { core::mem::zeroed() };
        info.instance_size = size;
        info
    }

    #[test]
    fn measure_payloads_without_counting_unused_space_in_rounded_slots() {
        unsafe {
            let raw = create(ignore);
            let heap = &*raw;
            let thread = create_mutator(heap);
            let mut plain = info(129);
            let mut array = info(-4);
            for ty in [&mut plain, &mut array] {
                ty.type_info = ptr::from_ref(ty);
                let slot = allocate(&mut *thread, 144, false);
                slot.cast::<KRef>().write(crate::gc::ALLOCATED);
                let obj = slot.add(WORD).cast::<ArrayHeader>();
                (*obj).type_info_or_meta = ptr::from_mut(ty).cast();
                if ty.instance_size < 0 {
                    (*obj).count = 29;
                }
            }
            destroy_mutator(thread);
            prepare(heap);
            let batch = sweep_heap(heap, false);
            assert_eq!((batch.kept, batch.bytes, batch.extra_marks), (2, 288, 2));
            prepare(heap);
            let batch = sweep_heap(heap, false);
            assert_eq!((batch.kept, batch.swept), (0, 2));
            destroy(raw);
        }
    }

    #[test]
    fn retain_the_body_until_a_previous_finalizer_has_published_completion() {
        let mut ty = info(16);
        ty.flags = HAS_FINALIZER;
        let mut cell = [ptr::null_mut::<u8>(); 1 + EXTRA_SIZE / WORD];
        let mut slot = [ptr::null_mut::<u8>(); 3];
        unsafe {
            let link = cell.as_mut_ptr().cast::<u8>();
            let meta = link.add(WORD);
            let obj = slot.as_mut_ptr().add(1).cast::<u8>();
            cell[1] = ptr::from_mut(&mut ty).cast();
            slot[1] = meta;
            flags(meta).store(RELEASE_ON_MAIN, Relaxed);
            weak_or_base(meta).store(obj.map_addr(|p| p | 1), Relaxed);
            let mut first = SweepStats::default();
            assert!(first.visit(slot.as_mut_ptr().cast(), false, true));
            assert_eq!(first.main.head, link);
            assert!(first.regular.head.is_null());
            assert_eq!(weak_or_base(meta).load(Acquire), obj);
            assert!(weak_wrapper(meta).is_null());

            let mut second = SweepStats::default();
            assert!(second.visit(slot.as_mut_ptr().cast(), false, true));
            assert!(second.main.head.is_null() && second.regular.head.is_null());
            assert_eq!(second.extra_marks, 1);
            finalize(link);
            assert!(!second.visit(slot.as_mut_ptr().cast(), false, true));
            assert_eq!(slot[1], cell[1]);
            assert_ne!(flags(meta).load(Acquire) & SWEEPABLE, 0);
            assert!(weak_or_base(meta).load(Acquire).is_null());
        }
    }

    #[test]
    fn metadata_only_cleanup_unlinks_the_body_and_chains_each_cell_once() {
        let mut ty = info(16);
        let mut cells = [[ptr::null_mut::<u8>(); 1 + EXTRA_SIZE / WORD]; 2];
        let mut batch = SweepStats::default();
        let mut previous = ptr::null_mut();
        for cell in &mut cells {
            unsafe {
                let link = cell.as_mut_ptr().cast::<u8>();
                let meta = link.add(WORD);
                cell[1] = ptr::from_mut(&mut ty).cast();
                let mut slot = [ptr::null_mut(), meta, ptr::null_mut()];
                flags(meta).store(RELEASE_ON_MAIN, Relaxed);
                weak_or_base(meta).store(slot.as_mut_ptr().add(1).cast(), Relaxed);
                assert!(!batch.visit(slot.as_mut_ptr().cast(), false, false));
                assert_eq!(batch.regular.head, link);
                assert!(batch.main.head.is_null());
                assert_eq!(cell[0], previous);
                assert!(weak_or_base(meta).load(Acquire).is_null());
                assert_eq!(flags(meta).load(Acquire) & SWEEPABLE, 0);
                previous = link;
            }
        }
        assert_eq!((batch.kept, batch.swept), (0, 2));
        for cell in &mut cells {
            unsafe {
                let link = cell.as_mut_ptr().cast::<u8>();
                finalize(link);
                assert_ne!(flags(link.add(WORD)).load(Acquire) & SWEEPABLE, 0);
            }
        }
    }
}
