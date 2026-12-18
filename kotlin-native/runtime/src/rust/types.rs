/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Kotlin RTTI, cast checks, and interface dispatch.
use crate::{
    memory::{type_info, UpdateReturnRef},
    InterfaceTableRecord, KRef, TypeInfo,
};
use core::ptr;
use core::sync::atomic::{AtomicPtr, Ordering::Relaxed};

const INTERFACE: i32 = 1 << 2;
const SHOW_PACKAGE: i32 = 1 << 8;
const SHOW_RELATIVE: i32 = 1 << 9;

#[no_mangle]
unsafe extern "C" fn IsSubInterface(info: *const TypeInfo, target: *const TypeInfo) -> bool {
    for index in 0..(*info).interfaces_count {
        if *(*info).interfaces.add(index as usize) == target {
            return true;
        }
    }
    false
}

#[no_mangle]
unsafe extern "C" fn IsSubtype(mut info: *const TypeInfo, target: *const TypeInfo) -> bool {
    if (*target).flags & INTERFACE != 0 {
        return IsSubInterface(info, target);
    }
    while !info.is_null() {
        if info == target {
            return true;
        }
        info = (*info).super_type;
    }
    false
}

#[no_mangle]
pub(crate) unsafe extern "C" fn IsInstanceInternal(obj: KRef, target: *const TypeInfo) -> bool {
    IsSubtype(type_info(obj), target)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_TypeInfo_isInstance(obj: KRef, target: *const TypeInfo) -> bool {
    IsInstanceInternal(obj, target)
}

#[no_mangle]
unsafe extern "C" fn IsSubclassFast(info: *const TypeInfo, lo: i32, hi: i32) -> bool {
    let id = (*info).class_id;
    lo <= id && id <= hi
}

#[no_mangle]
unsafe extern "C" fn IsArray(obj: KRef) -> bool {
    (*type_info(obj)).instance_size < 0
}

#[no_mangle]
unsafe extern "C" fn Kotlin_TypeInfo_getPackageName(
    info: *const TypeInfo,
    check_flags: bool,
    slot: *mut KRef,
) -> KRef {
    if check_flags && (*info).flags & SHOW_PACKAGE == 0 {
        return ptr::null_mut();
    }
    let name = (*info).package_name;
    UpdateReturnRef(slot, name);
    name
}

#[no_mangle]
unsafe extern "C" fn Kotlin_TypeInfo_getRelativeName(
    info: *const TypeInfo,
    check_flags: bool,
    slot: *mut KRef,
) -> KRef {
    if check_flags && (*info).flags & SHOW_RELATIVE == 0 {
        return ptr::null_mut();
    }
    let name = (*info).relative_name;
    UpdateReturnRef(slot, name);
    name
}

#[no_mangle]
unsafe extern "C-unwind" fn Kotlin_TypeInfo_findAssociatedObject(
    info: *const TypeInfo,
    key: *const TypeInfo,
    slot: *mut KRef,
) -> KRef {
    let mut record = (*info).associated_objects;
    if !record.is_null() {
        while !(*record).key.is_null() {
            if (*record).key == key {
                return ((*record).getter)(slot);
            }
            record = record.add(1);
        }
    }
    UpdateReturnRef(slot, ptr::null_mut());
    ptr::null_mut()
}

// The caller checks the returned ID. On a miss return the next record,
// clamping to the last entry for IDs above the table.
#[no_mangle]
#[inline(never)]
unsafe extern "C" fn LookupInterfaceTableRecord(
    table: *const InterfaceTableRecord,
    size: i32,
    id: i32,
) -> *const InterfaceTableRecord {
    let mut lo = 0;
    let mut hi = size - 1;
    if size <= 8 {
        while lo < hi && (*table.add(lo as usize)).id < id {
            lo += 1;
        }
    } else {
        while lo < hi {
            let mid = lo + (hi - lo) / 2;
            if (*table.add(mid as usize)).id < id {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
    }
    table.add(lo as usize)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_internal_reflect_getObjectReferenceFieldsCount(obj: KRef) -> i32 {
    let info = type_info(obj);
    if (*info).instance_size < 0 {
        0
    } else {
        (*info).obj_offsets_count
    }
}

#[no_mangle]
unsafe extern "C" fn Kotlin_internal_reflect_getObjectReferenceFieldByIndex(
    obj: KRef,
    index: i32,
    slot: *mut KRef,
) -> KRef {
    let offset = *(*type_info(obj)).obj_offsets.add(index as usize);
    let location = obj.add(offset as usize).cast::<KRef>();
    let value = AtomicPtr::from_ptr(location).load(Relaxed);
    UpdateReturnRef(slot, value);
    value
}

#[cfg(test)]
mod tests {
    use super::*;
    use core::mem::{offset_of, size_of};

    #[test]
    fn layout_matches_memory_cpp() {
        assert_eq!(size_of::<crate::ArrayHeader>(), 16);
        assert_eq!(offset_of!(TypeInfo, instance_size), 20);
        assert_eq!(offset_of!(TypeInfo, obj_offsets), 32);
        assert_eq!(offset_of!(TypeInfo, interfaces), 48);
        assert_eq!(offset_of!(TypeInfo, flags), 88);
        assert_eq!(
            offset_of!(TypeInfo, associated_objects),
            if cfg!(target_vendor = "apple") {
                104
            } else {
                96
            }
        );
    }

    #[test]
    fn lookup_returns_a_valid_record_for_hits_and_misses() {
        let table: [_; 32] = core::array::from_fn(|i| InterfaceTableRecord {
            id: (2 * i + 1) as i32,
            vtable_size: 0,
            vtable: ptr::null(),
        });
        for size in 1..=table.len() {
            for id in -1..=66 {
                let pos = table[..size].partition_point(|r| r.id < id).min(size - 1);
                let found = unsafe { LookupInterfaceTableRecord(table.as_ptr(), size as i32, id) };
                assert!(ptr::eq(found, &table[pos]));
            }
        }
    }

    #[test]
    fn tagged_and_meta_headers_resolve_to_the_same_class() {
        let mut base: TypeInfo = unsafe { core::mem::zeroed() };
        base.type_info = &base;
        let mut derived: TypeInfo = unsafe { core::mem::zeroed() };
        derived.type_info = &derived;
        derived.super_type = &base;
        let info = (&raw mut derived).cast::<u8>();
        let mut meta = info;
        for mut header in [info, info.map_addr(|p| p | 3), (&raw mut meta).cast()] {
            let obj = (&raw mut header).cast();
            unsafe {
                assert!(IsInstanceInternal(obj, &base));
                assert!(IsInstanceInternal(obj, &derived));
                assert!(!IsSubtype(&base, &derived));
            }
        }
    }
}
