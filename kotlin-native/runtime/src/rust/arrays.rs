/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Array intrinsics. As in Natives.h, elements start at sizeof(ArrayHeader)
//! rounded up to the element alignment. The 64-bit header is already aligned
//! for all supported element types. Use raw pointers, since Kotlin permits
//! aliased and overlapping arrays and does not guarantee exclusive access.

use crate::{
    gc,
    memory::{AllocArrayInstance, UpdateHeapRef, UpdateReturnRef},
    ArrayHeader, KRef,
};
use core::{
    mem::size_of,
    ptr,
    sync::atomic::{AtomicPtr, Ordering::Relaxed},
};

extern "C-unwind" {
    static theEmptyArray: u8;
    pub(super) static theByteArrayTypeInfo: *const u8;
    static theCharArrayTypeInfo: *const u8;
    pub(super) fn ThrowArrayIndexOutOfBoundsException() -> !;
    fn ThrowIllegalArgumentException() -> !;
    fn checkRangeIndexes(from: i32, to: i32, size: i32);
}

#[inline(always)]
pub(super) unsafe fn count(array: KRef) -> u32 {
    (*array.cast::<ArrayHeader>()).count
}

#[inline(always)]
pub(super) unsafe fn data<T>(array: KRef) -> *mut T {
    array.add(size_of::<ArrayHeader>()).cast()
}

#[inline(always)]
unsafe fn element<T>(array: KRef, index: i32) -> *mut T {
    // All lengths fit in i32. A single unsigned check also rejects negatives.
    if index as u32 >= count(array) {
        ThrowArrayIndexOutOfBoundsException()
    }
    data::<T>(array).add(index as usize)
}

#[inline(always)]
unsafe fn check_copy(src: KRef, from: i32, dst: KRef, to: i32, len: i32) {
    // The sum of two non-negative i32s fits in a u32.
    if len < 0
        || from < 0
        || to < 0
        || from as u32 + len as u32 > count(src)
        || to as u32 + len as u32 > count(dst)
    {
        ThrowArrayIndexOutOfBoundsException()
    }
}

macro_rules! primitive_array {
    ($module:ident, $name:tt, $element:ty) => {
        mod $module {
            use super::*;

            #[export_name = concat!("Kotlin_", $name, "Array_getArrayLength")]
            pub unsafe extern "C" fn length(array: KRef) -> i32 {
                count(array) as i32
            }

            #[export_name = concat!("Kotlin_", $name, "Array_get")]
            pub unsafe extern "C-unwind" fn get(array: KRef, index: i32) -> $element {
                *element::<$element>(array, index)
            }

            #[export_name = concat!("Kotlin_", $name, "Array_set")]
            pub unsafe extern "C-unwind" fn set(array: KRef, index: i32, value: $element) {
                *element(array, index) = value
            }

            #[export_name = concat!("Kotlin_", $name, "Array_get_without_BoundCheck")]
            pub unsafe extern "C" fn get_unchecked(array: KRef, index: i32) -> $element {
                *data::<$element>(array).add(index as usize)
            }

            #[export_name = concat!("Kotlin_", $name, "Array_set_without_BoundCheck")]
            pub unsafe extern "C" fn set_unchecked(array: KRef, index: i32, value: $element) {
                *data::<$element>(array).add(index as usize) = value
            }

            primitive_array!(@bulk $name, $element);
            primitive_array!(@address $name, $element);
        }
    };
    (@bulk "NativePtr", $element:ty) => {};
    (@bulk $name:literal, $element:ty) => {
        #[export_name = concat!("Kotlin_", $name, "Array_fillImpl")]
        pub unsafe extern "C-unwind" fn fill(array: KRef, from: i32, to: i32, value: $element) {
            checkRangeIndexes(from, to, count(array) as i32);
            for i in from as usize..to as usize {
                *data::<$element>(array).add(i) = value;
            }
        }

        #[export_name = concat!("Kotlin_", $name, "Array_copyImpl")]
        pub unsafe extern "C-unwind" fn copy(src: KRef, from: i32, dst: KRef, to: i32, len: i32) {
            check_copy(src, from, dst, to, len);
            ptr::copy(data::<$element>(src).add(from as usize),
                      data::<$element>(dst).add(to as usize), len as usize);
        }
    };
    (@address "Boolean", $element:ty) => {};
    (@address "NativePtr", $element:ty) => {};
    (@address $name:literal, $element:ty) => {
        #[export_name = concat!("Kotlin_Arrays_get", $name, "ArrayAddressOfElement")]
        pub unsafe extern "C-unwind" fn address(array: KRef, index: i32) -> *mut $element {
            element(array, index)
        }
    };
}

primitive_array!(bytes, "Byte", i8);
primitive_array!(shorts, "Short", i16);
primitive_array!(chars, "Char", u16);
primitive_array!(ints, "Int", i32);
primitive_array!(longs, "Long", i64);
primitive_array!(floats, "Float", f32);
primitive_array!(doubles, "Double", f64);
primitive_array!(booleans, "Boolean", bool);
primitive_array!(pointers, "NativePtr", *mut u8);

#[inline(always)]
unsafe fn byte_range<const WIDTH: usize>(array: KRef, index: i32) -> *mut [u8; WIDTH] {
    if index < 0 || index as usize + WIDTH > count(array) as usize {
        ThrowArrayIndexOutOfBoundsException()
    }
    data::<u8>(array).add(index as usize).cast()
}

// Byte arrays can hold little-endian numeric values at unaligned offsets.
// The byte-array loads/stores let LLVM use native unaligned instructions.
macro_rules! byte_access {
    ($module:ident, $name:literal, $ty:ty) => {
        mod $module {
            use super::*;

            #[export_name = concat!("Kotlin_ByteArray_get", $name, "At")]
            pub unsafe extern "C-unwind" fn get(array: KRef, index: i32) -> $ty {
                <$ty>::from_le_bytes(*byte_range(array, index))
            }

            #[export_name = concat!("Kotlin_ByteArray_set", $name, "At")]
            pub unsafe extern "C-unwind" fn set(array: KRef, index: i32, value: $ty) {
                *byte_range(array, index) = value.to_le_bytes()
            }
        }
    };
}

byte_access!(short_at, "Short", i16);
byte_access!(char_at, "Char", u16);
byte_access!(int_at, "Int", i32);
byte_access!(long_at, "Long", i64);
byte_access!(float_at, "Float", f32);
byte_access!(double_at, "Double", f64);

#[inline(always)]
pub(super) unsafe fn return_ref(slot: *mut KRef, object: KRef) -> KRef {
    UpdateReturnRef(slot, object);
    object
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_emptyArray(slot: *mut KRef) -> KRef {
    return_ref(slot, ptr::addr_of!(theEmptyArray).cast_mut())
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_Array_getArrayLength(array: KRef) -> i32 {
    count(array) as i32
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Array_get(array: KRef, index: i32, slot: *mut KRef) -> KRef {
    return_ref(
        slot,
        AtomicPtr::from_ptr(element(array, index)).load(Relaxed),
    )
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_Array_get_without_BoundCheck(
    array: KRef,
    index: i32,
    slot: *mut KRef,
) -> KRef {
    return_ref(
        slot,
        AtomicPtr::from_ptr(data::<KRef>(array).add(index as usize)).load(Relaxed),
    )
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Array_set(array: KRef, index: i32, value: KRef) {
    UpdateHeapRef(element(array, index), value);
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_Array_set_without_BoundCheck(array: KRef, index: i32, value: KRef) {
    UpdateHeapRef(data::<KRef>(array).add(index as usize), value);
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Array_fillImpl(
    array: KRef,
    from: i32,
    to: i32,
    value: KRef,
) {
    checkRangeIndexes(from, to, count(array) as i32);
    let elements = data::<KRef>(array);
    gc::remember_range(array, elements.add(from as usize), (to - from) as usize);
    for i in from as usize..to as usize {
        AtomicPtr::from_ptr(elements.add(i)).store(value, Relaxed);
    }
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Array_copyImpl(
    src: KRef,
    from: i32,
    dst: KRef,
    to: i32,
    len: i32,
) {
    check_copy(src, from, dst, to, len);
    let from_ptr = data::<KRef>(src).add(from as usize);
    let to_ptr = data::<KRef>(dst).add(to as usize);
    // No safepoint occurs between this snapshot and the final store.
    gc::remember_range(dst, to_ptr, len as usize);
    let copy_ref = |i| {
        let value = AtomicPtr::from_ptr(from_ptr.add(i)).load(Relaxed);
        AtomicPtr::from_ptr(to_ptr.add(i)).store(value, Relaxed);
    };
    // Preserve heap reference semantics even for overlapping self copies.
    let indices = 0..len as usize;
    if src == dst && from < to {
        indices.rev().for_each(copy_ref);
    } else {
        indices.for_each(copy_ref);
    }
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_CharArray_copyOf(
    array: KRef,
    size: i32,
    slot: *mut KRef,
) -> KRef {
    if size < 0 {
        ThrowIllegalArgumentException()
    }
    let result = AllocArrayInstance(theCharArrayTypeInfo, size, slot);
    let len = count(array).min(size as u32) as usize;
    ptr::copy_nonoverlapping(data::<u16>(array), data(result), len);
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_ImmutableBlob_toByteArray(
    blob: KRef,
    start: i32,
    end: i32,
    slot: *mut KRef,
) -> KRef {
    if start < 0 || start > end || end as u32 > count(blob) {
        ThrowArrayIndexOutOfBoundsException()
    }
    let len = end - start;
    let result = AllocArrayInstance(theByteArrayTypeInfo, len, slot);
    ptr::copy_nonoverlapping(
        data::<u8>(blob).add(start as usize),
        data(result),
        len as usize,
    );
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_ImmutableBlob_asCPointerImpl(
    blob: KRef,
    offset: i32,
) -> *mut u8 {
    if offset as u32 > count(blob) {
        ThrowArrayIndexOutOfBoundsException()
    }
    data::<u8>(blob).add(offset as usize)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[repr(C)]
    struct Array<T, const N: usize> {
        header: ArrayHeader,
        values: [T; N],
    }

    impl<T, const N: usize> Array<T, N> {
        fn new(values: [T; N]) -> Self {
            Self {
                header: ArrayHeader {
                    type_info_or_meta: ptr::null_mut(),
                    count: N as u32,
                },
                values,
            }
        }

        fn object(&mut self) -> KRef {
            ptr::from_mut(self).cast()
        }
    }

    #[test]
    fn unaligned_byte_access_is_little_endian() {
        let mut array = Array::new([0u8; 9]);
        unsafe {
            long_at::set(array.object(), 1, 0x0102_0304_0506_0708);
            assert_eq!(array.values, [0, 8, 7, 6, 5, 4, 3, 2, 1]);
            assert_eq!(int_at::get(array.object(), 3), 0x0304_0506);
            let nan_bits = 0x7ff8_0000_0000_1234;
            double_at::set(array.object(), 1, f64::from_bits(nan_bits));
            assert_eq!(double_at::get(array.object(), 1).to_bits(), nan_bits);
        }
    }

    #[test]
    fn overlapping_copy_both_directions() {
        let mut array = Array::new([1i32, 2, 3, 4]);
        let object = array.object();
        unsafe {
            ints::copy(object, 0, object, 1, 3);
            assert_eq!(array.values, [1, 1, 2, 3]);
            ints::copy(object, 1, object, 0, 3);
            assert_eq!(array.values, [1, 2, 3, 3]);
            ints::copy(object, 4, object, 4, 0);
        }
    }

    #[test]
    fn object_copy_preserves_overlap_and_roots_the_result() {
        let a = &mut 1u8 as KRef;
        let b = &mut 2u8 as KRef;
        let mut array = Array::new([a, b, ptr::null_mut()]);
        let object = array.object();
        let mut slot = ptr::null_mut();
        unsafe {
            Kotlin_Array_copyImpl(object, 0, object, 1, 2);
            assert_eq!(array.values, [a, a, b]);
            assert_eq!(Kotlin_Array_get(object, 2, &mut slot), b);
            assert_eq!(slot, b);
            Kotlin_Array_copyImpl(object, 1, object, 0, 2);
            assert_eq!(array.values, [a, b, b]);
        }
    }

    #[export_name = "ThrowArrayIndexOutOfBoundsException"]
    extern "C-unwind" fn out_of_bounds() -> ! {
        panic!("out of bounds")
    }

    #[test]
    #[should_panic(expected = "out of bounds")]
    fn copy_does_not_wrap() {
        let mut array = Array::new([0u8; 4]);
        let object = array.object();
        unsafe { bytes::copy(object, i32::MAX, object, 0, i32::MAX) }
    }

    #[test]
    #[should_panic(expected = "out of bounds")]
    fn rejects_partial_byte_access() {
        let mut array = Array::new([0u8; 8]);
        unsafe {
            long_at::get(array.object(), 1);
        }
    }
}
