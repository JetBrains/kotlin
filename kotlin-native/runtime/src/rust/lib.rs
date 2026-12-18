/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Kotlin/Native runtime bitcode. Keep this crate freestanding. The final link is
//! performed by konanc and does not include Rust's standard library or panic runtime.
#![no_std]
#![allow(non_snake_case)]

#[cfg(not(target_pointer_width = "64"))]
compile_error!("The Kotlin/Native Rust runtime requires a 64-bit target.");

#[cfg(test)]
extern crate std;

mod arrays;
mod boxing;
#[cfg(not(test))]
mod exceptions;
mod external;
mod gc;
mod heap;
mod interop;
mod logging;
mod math;
mod memory;
mod monitor;
mod pacer;
mod platform;
#[cfg(test)]
mod properties;
mod regex;
mod runtime;
mod safepoint;
mod strings;
mod sync;
mod tls;
mod types;
mod worker;

pub(crate) type KRef = *mut u8;

#[repr(C)]
pub(crate) struct ArrayHeader {
    pub type_info_or_meta: KRef,
    pub count: u32,
}

#[repr(C)]
struct InterfaceTableRecord {
    id: i32,
    vtable_size: u32,
    vtable: *const *const u8,
}

#[repr(C)]
struct AssociatedObject {
    key: *const TypeInfo,
    getter: unsafe extern "C-unwind" fn(*mut KRef) -> KRef,
}

// The prefix up to and including associatedObjects in TypeInfo.h. Never use
// sizeof(TypeInfo) for vtable addressing. See the layout checks in cpp/Memory.cpp.
#[repr(C)]
pub(crate) struct TypeInfo {
    type_info: *const TypeInfo,
    extended_info: *const u8,
    unused: u32,
    instance_size: i32,
    super_type: *const TypeInfo,
    obj_offsets: *const i32,
    obj_offsets_count: i32,
    interfaces: *const *const TypeInfo,
    interfaces_count: i32,
    table_size: i32,
    table: *const InterfaceTableRecord,
    package_name: KRef,
    relative_name: KRef,
    flags: i32,
    class_id: i32,
    #[cfg(target_vendor = "apple")]
    writable_info: *mut u8,
    associated_objects: *const AssociatedObject,
}
