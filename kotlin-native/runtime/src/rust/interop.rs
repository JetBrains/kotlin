/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Native allocation and bulk copies for kotlinx.cinterop. Kotlin validates
//! sizes and offsets, then polls safepoints between chunks. The non-moving
//! heap keeps array addresses stable for the whole operation.
use crate::{arrays::data, KRef};
use core::ptr;

#[cfg(any(test, target_vendor = "apple"))]
pub(crate) mod apple;

extern "C" {
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn posix_memalign(out: *mut *mut u8, alignment: usize, size: usize) -> i32;
    fn free(p: *mut u8);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_interop_malloc(size: i64, alignment: i32) -> *mut u8 {
    if size < 0 || alignment <= 0 || !(alignment as u32).is_power_of_two() {
        return ptr::null_mut();
    }
    let alignment = alignment as usize;
    let size = (size as usize + alignment - 1) & !(alignment - 1);
    if size > isize::MAX as usize {
        return ptr::null_mut();
    }
    if alignment <= core::mem::align_of::<usize>() {
        return calloc(1, size);
    }
    let mut buffer = ptr::null_mut();
    if posix_memalign(&mut buffer, alignment, size) != 0 {
        return ptr::null_mut();
    }
    if size != 0 {
        buffer.write_bytes(0, size);
    }
    buffer
}

#[no_mangle]
unsafe extern "C" fn Kotlin_interop_free(buffer: *mut u8) {
    free(buffer);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_CPointer_CopyMemory(dst: *mut u8, src: *const u8, bytes: i32) {
    ptr::copy_nonoverlapping(src, dst, bytes as usize);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_interop_zeroMemoryChunk(dst: *mut u8, bytes: i32) {
    dst.write_bytes(0, bytes as usize);
}

#[no_mangle]
unsafe extern "C" fn Kotlin_interop_copyMemoryChunk(
    dst: *mut u8,
    src: *const u8,
    total: i64,
    done: i64,
    bytes: i32,
) {
    // Test overlap of the entire transfer. memmove on each chunk alone
    // would overwrite the source of a later chunk for a right shift.
    let backwards = dst.addr() > src.addr() && dst.addr() - src.addr() < total as usize;
    let offset = if backwards {
        total - done - bytes as i64
    } else {
        done
    } as usize;
    ptr::copy(src.add(offset), dst.add(offset), bytes as usize);
}

macro_rules! array_chunks {
    ($get:ident, $put:ident) => {
        #[no_mangle]
        unsafe extern "C" fn $get(src: *const u8, dst: KRef, total: i64, done: i64, bytes: i32) {
            Kotlin_interop_copyMemoryChunk(data(dst), src, total, done, bytes);
        }

        #[no_mangle]
        unsafe extern "C" fn $put(src: KRef, dst: *mut u8, total: i64, done: i64, bytes: i32) {
            Kotlin_interop_copyMemoryChunk(dst, data(src), total, done, bytes);
        }
    };
}

array_chunks!(
    Kotlin_interop_getByteArrayChunk,
    Kotlin_interop_putByteArrayChunk
);
array_chunks!(
    Kotlin_interop_getCharArrayChunk,
    Kotlin_interop_putCharArrayChunk
);

#[no_mangle]
unsafe extern "C" fn Kotlin_arrayGetElementAddress(array: KRef, index: i32) -> *mut KRef {
    data::<KRef>(array).add(index as usize)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_intArrayGetElementAddress(array: KRef, index: i32) -> *mut i32 {
    data::<i32>(array).add(index as usize)
}

#[no_mangle]
unsafe extern "C" fn Kotlin_longArrayGetElementAddress(array: KRef, index: i32) -> *mut i64 {
    data::<i64>(array).add(index as usize)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn overlapping_multichunk_moves() {
        for (src, dst) in [(0, 3), (3, 0), (0, 0)] {
            let mut array = core::array::from_fn::<_, 32, _>(|i| i as u8);
            let mut expected = array;
            expected.copy_within(src..src + 25, dst);
            let base = array.as_mut_ptr();
            for done in (0..25).step_by(7) {
                unsafe {
                    Kotlin_interop_copyMemoryChunk(
                        base.add(dst),
                        base.add(src),
                        25,
                        done,
                        (25 - done).min(7) as i32,
                    );
                }
            }
            assert_eq!(array, expected);
        }
    }

    #[test]
    fn native_allocation_is_zeroed_and_aligned() {
        unsafe {
            for align in [1, 2, 4, 8, 16, 64, 4096] {
                let ptr = Kotlin_interop_malloc(43, align);
                assert!(!ptr.is_null());
                assert_eq!(ptr.addr() % align as usize, 0);
                assert_eq!(core::slice::from_raw_parts(ptr, 43), [0; 43]);
                Kotlin_interop_free(ptr);
            }
            assert!(Kotlin_interop_malloc(-1, 8).is_null());
            assert!(Kotlin_interop_malloc(32, 3).is_null());
        }
    }
}
