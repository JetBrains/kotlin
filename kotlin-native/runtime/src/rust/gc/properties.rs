/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Deterministic interleavings of snapshot marking and mutator barriers.
//! A mutator can save aliases to everything it can reach when it resumes or
//! promotes a weak reference. All stores are restricted to those aliases.
//! With no other sources of references, exactly that union must survive.

use super::{link, Cycle, MarkStack, END, SCANNED_ARRAY};
use crate::{ArrayHeader, KRef, TypeInfo};
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::Relaxed};

const N: usize = 8;
const LENGTH: usize = 129;

#[repr(C)]
struct Cell<const SLOTS: usize> {
    mark: KRef,
    header: ArrayHeader,
    fields: [KRef; SLOTS],
}

impl<const SLOTS: usize> Cell<SLOTS> {
    fn new(info: KRef) -> Self {
        Self {
            mark: ptr::null_mut(),
            header: ArrayHeader {
                type_info_or_meta: info,
                count: SLOTS as u32,
            },
            fields: [ptr::null_mut(); SLOTS],
        }
    }

    fn object(&mut self) -> KRef {
        // Preserve provenance for the mark word and all fields.
        let cell = ptr::from_mut(self);
        unsafe { ptr::addr_of_mut!((*cell).header).cast() }
    }
}

fn descriptor(info: &mut TypeInfo, size: i32, count: i32) -> KRef {
    static OFFSETS: [i32; 2] = [16, 24];
    info.instance_size = size;
    info.obj_offsets_count = count;
    info.obj_offsets = OFFSETS.as_ptr();
    let address = ptr::from_mut(info);
    info.type_info = address;
    address.cast()
}

// Vertex zero is an array with references on opposite sides of the bulk
// barrier's 128-slot batch boundary. Odd vertices have a single field.
unsafe fn field(objects: &[KRef; N], owner: usize, slot: usize) -> *mut KRef {
    let index = if owner == 0 {
        (LENGTH - 1) * slot
    } else {
        slot
    };
    objects[owner]
        .cast::<ArrayHeader>()
        .add(1)
        .cast::<KRef>()
        .add(index)
}

pub(crate) fn check(data: &[u8]) {
    // Bits 0..2 encode one to eight graph rows. The higher bits control
    // termination. Each subsequent byte drives one mutator or marker step.
    let (mode, input) = data.split_first().unwrap_or((&0, &[]));
    let (graph, steps) = input.split_at(input.len().min((mode & 7) as usize + 1));
    // Keep descriptors, objects and the collector private to this trace.
    let [mut array, mut single, mut pair]: [TypeInfo; 3] = unsafe { core::mem::zeroed() };
    let mut root = Cell::<LENGTH>::new(descriptor(&mut array, -8, 1));
    let types = [descriptor(&mut pair, 32, 2), descriptor(&mut single, 32, 1)];
    let mut nodes: [_; N - 1] = core::array::from_fn(|i| Cell::<2>::new(types[(i + 1) % 2]));
    let mut objects = [root.object(); N];
    for (object, node) in objects[1..].iter_mut().zip(&mut nodes) {
        *object = node.object();
    }
    let cycle = Cycle::new();
    let mut work = MarkStack::new(END);

    // Low and high nibbles give the initial successors. Values 8..15 mean
    // null. Compute transitive closure over integers before mutating edges.
    let mut reachable: [u8; N] = core::array::from_fn(|i| 1 << i);
    for (i, &edges) in graph.iter().enumerate() {
        for j in 0..2 - i % 2 {
            let to = ((edges >> (4 * j)) & 15) as usize;
            if to < N {
                reachable[i] |= 1 << to;
                unsafe { field(&objects, i, j).write(objects[to]) }
            }
        }
    }
    for via in 0..N {
        let edges = reachable[via];
        for set in &mut reachable {
            if *set & (1 << via) != 0 {
                *set |= edges;
            }
        }
    }

    // Only the array is a root. Until its scan completes the marker relies
    // on mutators to publish deleted edges, even though its link is set.
    let mut live = reachable[0];
    let mut seen = 1u8;
    let mut marked = 0;
    unsafe { work.visit(objects[0], None) }
    cycle.begin();
    for &op in steps {
        let i = (op & 7) as usize;
        let arg = ((op >> 3) & 7) as usize;
        unsafe {
            match op >> 6 {
                0 | 1 if live & (1 << i) != 0 => {
                    let second = i % 2 == 0 && op >> 6 == 1;
                    let slot = field(&objects, i, usize::from(second));
                    let value = if i != arg && live & (1 << arg) != 0 {
                        objects[arg]
                    } else {
                        ptr::null_mut()
                    };
                    let slot = AtomicPtr::from_ptr(slot);
                    let old = slot.load(Relaxed);
                    cycle.remember(old);
                    slot.store(value, Relaxed);
                    assert!(old.is_null() || !link(old).load(Relaxed).is_null());
                }
                2 if arg < 4 => {
                    let count = [1, 127, 128, LENGTH][arg];
                    let slots = field(&objects, 0, 0);
                    cycle.remember_range(objects[0], slots, count);
                    for j in 0..count {
                        AtomicPtr::from_ptr(slots.add(j)).store(ptr::null_mut(), Relaxed);
                    }
                }
                2 if arg < 6 => marked += work.drain(),
                2 => marked += cycle.drain(),
                3 => {
                    assert_eq!(cycle.weak_read(objects[i]), objects[i]);
                    live |= reachable[i];
                }
                _ => continue,
            }
            // No mark may disappear, no inaccessible object may be retained,
            // and every object counted as scanned must have been discovered.
            let mut observed = 0u8;
            for (id, object) in objects.iter().enumerate() {
                if !link(*object).load(Relaxed).is_null() {
                    observed |= 1 << id;
                }
            }
            assert_eq!(seen & !observed, 0);
            assert_eq!(observed & !live, 0);
            assert!(marked <= u64::from(observed.count_ones()));
            assert_eq!(
                work.head == END,
                link(objects[0]).load(Relaxed) == SCANNED_ARRAY
            );
            seen = observed;
        }
    }

    // A weak read already admitted when the marker tries to close may
    // publish one last object while the collector waits for suspension.
    let pending = mode & 8 != 0;
    let attempts = u32::from(mode & 16 == 0);
    let promoted = (mode >> 5) as usize;
    let producer = pending.then(|| cycle.enter().unwrap());
    if pending {
        live |= reachable[promoted];
        assert!(!cycle.try_close());
    }
    unsafe {
        let result = cycle.mark(work.head, attempts, || {
            if let Some(producer) = producer {
                producer.publish(objects[promoted]);
            }
        });
        assert!(result.closed && !cycle.marking());
        assert_eq!(result.suspended, pending || attempts == 0);
        assert_eq!(marked + result.marked, u64::from(live.count_ones()));
        assert_eq!(link(objects[0]).load(Relaxed), SCANNED_ARRAY);
        for (i, &object) in objects.iter().enumerate() {
            let keep = live & (1 << i) != 0;
            assert_eq!(!link(object).load(Relaxed).is_null(), keep);
            let expected = if keep { object } else { ptr::null_mut() };
            assert_eq!(cycle.weak_read(object), expected);
        }
    }
    cycle.end();
}

#[test]
fn deletion_before_scan_and_promotion_during_suspension() {
    // 0 -> {1,2}, 1 -> 3 -> 1, 2 -> {4,5}. Drop both array edges
    // before scanning it, promote 6, then publish 7 during suspension.
    check(&[
        0xef, 0x21, 0x03, 0x54, 0x01, 0xf2, 0xff, 0xff, 0xff, 0x98, 0xa0, 0xc6,
    ]);
}

#[test]
#[ignore = "exhaustive three-byte input space, use an optimized test binary"]
fn all_three_byte_traces() {
    for bits in 0..=0xff_ffff_u32 {
        check(&bits.to_le_bytes()[..3]);
    }
}
