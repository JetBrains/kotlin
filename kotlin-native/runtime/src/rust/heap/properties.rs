/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Simulate two mutators and one collector. The model stores allocation order,
//! requested sizes and lifetime states. It has no pages or intrusive lists.

use super::*;
use crate::{gc, ArrayHeader, KRef, TypeInfo};
use core::sync::atomic::Ordering::Relaxed;
use std::vec::Vec;

// Boundary payloads, with an optional extra word to cross into the next bin.
const LENGTHS: [usize; 32] = [
    0, 1, 7, 8, 16, 24, 32, 64, 96, 104, 105, 120, 128, 136, 248, 256, 264, 504, 512, 520, 1016,
    1024, 1032, 2024, 2025, 2048, 4096, 8192, 16384, 32768, 65535, 65536,
];

#[derive(PartialEq)]
enum State {
    Array,
    Finalizable,
    Pending,
    Finalized,
}

struct Item {
    body: KRef,
    cell: KRef,
    state: State,
    len: usize,
    stamp: u8,
}

fn check_fill(bytes: &[u8], value: u8) {
    // Let memcmp handle long payloads without a coverage edge per byte.
    let pattern = [value; 256];
    for chunk in bytes.chunks(pattern.len()) {
        assert!(
            chunk == &pattern[..chunk.len()],
            "expected fill byte {value}"
        );
    }
}

impl Item {
    unsafe fn new(owner: &mut Mutator, op: u8, stamp: u8, array: &TypeInfo, ty: &TypeInfo) -> Self {
        let item = if op & 63 == 63 {
            let body = objects::new_object(owner, ty);
            let meta = objects::metadata(body).unwrap();
            Self {
                body,
                cell: meta.sub(8),
                state: State::Finalizable,
                len: 8,
                stamp,
            }
        } else {
            let len = LENGTHS[op as usize & 31] + if op & 32 == 0 { 0 } else { 8 };
            let body = objects::new_array(owner, array, len as u32);
            Self {
                body,
                cell: null_mut(),
                state: State::Array,
                len,
                stamp,
            }
        };
        assert_eq!(item.body.addr() % 8, 0);
        assert!(gc::link(item.body).load(Relaxed).is_null());
        // Check the whole returned payload, including recycled runs. Poison it
        // before publication, so stale bytes are visible on the next reuse.
        let payload = item.payload();
        check_fill(core::slice::from_raw_parts(payload, item.len), 0);
        payload.write_bytes(stamp, item.len);
        item
    }

    unsafe fn payload(&self) -> KRef {
        self.body
            .add(if self.state == State::Array { 16 } else { 8 })
    }

    fn bytes(&self) -> usize {
        if self.state == State::Array {
            24 + self.len.next_multiple_of(8)
        } else {
            24
        }
    }

    // The scheduler charges slot padding and the extra 40-byte metadata
    // cell. Public object bytes count the 8-byte aligned body and GC
    // link only. Derive capacities without consulting the lookup table.
    fn capacity(&self) -> usize {
        let n = self.bytes();
        match n {
            _ if self.state != State::Array => n + 40,
            129..=2048 => n
                .next_multiple_of(n.next_power_of_two() / 8)
                .min((n - 24).next_power_of_two() + 24),
            2049..=65560 => 24 + (n - 24).next_multiple_of((n - 24).next_power_of_two() / 8),
            _ => n,
        }
    }
}

unsafe fn verify(heap: &Heap, items: &[Item]) {
    extern "C" fn record(out: *mut c_void, slot: KRef) {
        unsafe { (*out.cast::<Vec<KRef>>()).push(slot) }
    }
    // Compare both sets of addresses before touching any survivor.
    for extra in [false, true] {
        let mut actual = Vec::<KRef>::new();
        visit(heap, extra, (&raw mut actual).cast(), record);
        let mut expected = Vec::new();
        for item in items {
            if !extra {
                expected.push(item.body.wrapping_sub(8));
            } else if item.state != State::Array {
                expected.push(item.cell);
            }
        }
        actual.sort_unstable();
        expected.sort_unstable();
        assert_eq!(actual, expected);
    }
    for item in items {
        assert!(gc::link(item.body).load(Relaxed).is_null());
        if item.state == State::Array {
            assert_eq!((*item.body.cast::<ArrayHeader>()).count as usize, item.len);
        } else {
            assert_eq!(objects::metadata(item.body), Some(item.cell.add(8)));
        }
        let bytes = core::slice::from_raw_parts(item.payload(), item.len);
        check_fill(bytes, item.stamp);
    }
}

unsafe fn finish(items: &mut [Item]) {
    for item in items {
        if item.state == State::Pending {
            sweep::finalize(item.cell);
            item.state = State::Finalized;
        }
    }
}

unsafe fn collect(
    heap: &Heap,
    owners: &mut [Mutator; 2],
    items: &mut Vec<Item>,
    op: u8,
    fresh: impl FnOnce(&mut Mutator) -> Option<Item>,
) {
    verify(heap, items);
    let count = items.len();
    let mut extra_marks = 0;
    let mut reclaimed_cells = 0;
    let mut queued = Vec::new();
    let mut index = 0;
    items.retain_mut(|item| {
        let root = op & (1 << (index % 4)) != 0;
        index += 1;
        if item.state == State::Pending {
            extra_marks += 1;
        } else if item.state == State::Finalized {
            reclaimed_cells += 1;
            return false;
        } else if root {
            let link = if op & 16 == 0 {
                ptr::without_provenance_mut(1)
            } else {
                extra_marks += 1;
                gc::ALLOCATED
            };
            gc::link(item.body).store(link, Relaxed);
        } else if item.state == State::Finalizable {
            item.state = State::Pending;
            queued.push(item.cell);
            extra_marks += 1;
        } else {
            return false;
        }
        true
    });
    for owner in &mut *owners {
        reset_mutator(owner);
    }
    prepare(heap);
    // Mutators can already allocate after the final pause. Objects born
    // here do not appear in the sweep totals but must be visitable.
    let late = fresh(&mut owners[0]);
    let stats = sweep::sweep_heap(heap, false);
    assert_eq!(stats.kept as usize, items.len());
    assert_eq!(stats.swept as usize, count - items.len());
    assert_eq!(stats.bytes, items.iter().map(Item::bytes).sum());
    assert_eq!(stats.extra_marks, extra_marks);
    let queues = stats.into_queues();
    assert_eq!(queues.count() as usize, queued.len());
    let mut cell = queues.regular.head;
    while !queued.is_empty() {
        let i = queued
            .iter()
            .position(|&expected| expected == cell)
            .unwrap();
        queued.swap_remove(i);
        cell = cell.cast::<KRef>().read();
    }
    assert!(cell.is_null());
    let meta = sweep::sweep_extra(heap);
    assert_eq!(meta.swept, reclaimed_cells);
    assert_eq!(meta.bytes, 32 * meta.kept as usize);
    assert_eq!(
        meta.kept as usize,
        items.iter().filter(|x| x.state != State::Array).count()
    );
    items.extend(late);
    verify(heap, items);
}

pub(crate) fn check(data: &[u8]) {
    extern "C" fn ignore(_: usize) {}
    // Only the test controls marks. Both descriptors outlive the private
    // heap and every mutator call is serialized, including handoff.
    unsafe {
        let mut array: TypeInfo = core::mem::zeroed();
        array.instance_size = -1;
        array.type_info = &array;
        let mut ty: TypeInfo = core::mem::zeroed();
        ty.instance_size = 16;
        ty.flags = sweep::HAS_FINALIZER;
        ty.type_info = &ty;
        let raw = create(ignore);
        let heap = &*raw;
        let mut owners = [Mutator::new(heap), Mutator::new(heap)];
        let mut items = Vec::new();
        // One instruction per byte, at most 96 objects. Allocation selects
        // an owner (bit 6) and size. Collection repeats a four-bit root
        // mask in insertion order, with optional black marks (bit 4) and
        // a post-pause allocation (bit 5). Other operations detach a
        // mutator or finish previously queued finalizers.
        for (i, &op) in data.iter().take(96).enumerate() {
            let stamp = i as u8 + 1;
            match op {
                0..=127 => items.push(Item::new(
                    &mut owners[(op >> 6) as usize],
                    op,
                    stamp,
                    &array,
                    &ty,
                )),
                128..=191 => collect(heap, &mut owners, &mut items, op, |owner| {
                    (op & 32 != 0).then(|| Item::new(owner, 12, stamp, &array, &ty))
                }),
                192..=223 => {
                    let owner = &mut owners[op as usize & 1];
                    handoff_mutator(owner);
                    *owner = Mutator::new(heap);
                }
                _ => finish(&mut items),
            }
            let charged = heap.allocated.load(Relaxed)
                + heap.deferred.load(Relaxed)
                + owners[0].pending
                + owners[1].pending;
            assert_eq!(charged, items.iter().map(Item::capacity).sum());
            assert!(charged <= reserved_bytes(heap));
        }
        // Enqueue all unreachable bodies, drain, then let untouched spare
        // slabs expire. No payload, metadata or reservation can remain.
        for _ in 0..2 {
            collect(heap, &mut owners, &mut items, 0, |_| None);
            finish(&mut items);
        }
        assert!(items.is_empty());
        assert_eq!(reserved_bytes(heap), 0);
        destroy(raw);
    }
}

#[test]
fn transition_witnesses() {
    check(&[0x3f, 0x7f, 0x80, 0x80, 0xe0, 0x80]); // delayed finalizers
    check(&[12, 12, 12, 12, 0x85, 12, 0xc0, 76, 0x80]); // holes and handoff
    check(&[31, 31, 31, 31, 0x80, 95]); // refill precleared slab
    check(&[12, 15, 18, 21, 0x9f, 0xa0]); // black arrays and allocation after detach
}

#[test]
fn all_short_histories() {
    // All 4,096 length-four traces over two owners of 128-byte arrays,
    // a finalizable object, three collection modes, handoff and completion.
    const OPS: [u8; 8] = [12, 76, 0x3f, 0x80, 0x95, 0xaf, 0xc0, 0xe0];
    for mut n in 0..OPS.len().pow(4) {
        let trace = [(); 4].map(|_| {
            let op = OPS[n % OPS.len()];
            n /= OPS.len();
            op
        });
        check(&trace);
    }
}
