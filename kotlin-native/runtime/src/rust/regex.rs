/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Unicode canonical equivalence for RegexOption.CANON_EQ. Regex.cpp owns
//! the shared tables, including the compile-time index of 256-codepoint pages.

use crate::{
    arrays::{count, data, return_ref, ThrowArrayIndexOutOfBoundsException},
    memory::AllocArrayInstance,
    KRef,
};
use core::{ptr, slice};

#[repr(C)]
struct Index {
    keys: *const i32,
    offsets: *const u16,
    first: i32,
    last: i32,
}

#[repr(C)]
struct Decomposition {
    units: [i32; 4],
    len: i8,
}

#[repr(C)]
struct RegexTables {
    canonical: Index,
    single: Index,
    decomposition: Index,
    classes: *const i32,
    decompositions: *const Decomposition,
}

extern "C" {
    static Kotlin_Rust_regexTables: RegexTables;
    static theIntArrayTypeInfo: *const u8;
}

impl Index {
    // The table contains sorted distinct non-negative keys. Offsets include a
    // sentinel for the page following the last key, even for sparse tables.
    #[inline]
    unsafe fn lookup(&self, ch: i32) -> Option<usize> {
        if ch < self.first || ch > self.last {
            return None;
        }
        let page = self.offsets.add(ch as usize >> 8);
        let start = *page as usize;
        let end = *page.add(1) as usize;
        let keys = slice::from_raw_parts(self.keys.add(start), end - start);
        keys.binary_search(&ch).ok().map(|pos| start + pos)
    }
}

impl RegexTables {
    #[inline]
    unsafe fn mapping(&self, ch: i32) -> Option<&[i32]> {
        let index = self.decomposition.lookup(ch)?;
        let value = &*self.decompositions.add(index);
        value.units.get(..value.len as usize)
    }

    // Write only the mapped sequence. The regex engine supplies a fixed-size
    // scratch array, which may have preceding code points already stored in it.
    #[inline]
    unsafe fn write(&self, ch: i32, dst: *mut i32, capacity: usize) -> Option<usize> {
        if let Some(units) = self.mapping(ch) {
            if units.len() > capacity {
                return None;
            }
            ptr::copy_nonoverlapping(units.as_ptr(), dst, units.len());
            Some(units.len())
        } else if capacity > 0 {
            dst.write(ch);
            Some(1)
        } else {
            None
        }
    }
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_text_regex_getCanonicalClassInternal(ch: i32) -> i32 {
    let tables = &Kotlin_Rust_regexTables;
    tables
        .canonical
        .lookup(ch)
        .map_or(0, |i| *tables.classes.add(i))
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_text_regex_hasSingleCodepointDecompositionInternal(
    ch: i32,
) -> bool {
    Kotlin_Rust_regexTables.single.lookup(ch).is_some()
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_text_regex_getDecompositionInternal(
    ch: i32,
    slot: *mut KRef,
) -> KRef {
    let Some(units) = Kotlin_Rust_regexTables.mapping(ch) else {
        return return_ref(slot, ptr::null_mut());
    };
    let result = AllocArrayInstance(theIntArrayTypeInfo, units.len() as i32, slot);
    ptr::copy_nonoverlapping(units.as_ptr(), data(result), units.len());
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_text_regex_decomposeString(
    input: KRef,
    len: i32,
    output: KRef,
) -> i32 {
    if len as u32 > count(input) {
        ThrowArrayIndexOutOfBoundsException()
    }
    let src = data::<i32>(input);
    let dst = data::<i32>(output);
    let capacity = count(output) as usize;
    let mut written = 0;
    for i in 0..len as usize {
        let Some(n) =
            Kotlin_Rust_regexTables.write(*src.add(i), dst.add(written), capacity - written)
        else {
            ThrowArrayIndexOutOfBoundsException()
        };
        written += n;
    }
    written as i32
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_text_regex_decomposeCodePoint(
    ch: i32,
    output: KRef,
    from: i32,
) -> i32 {
    let capacity = count(output) as usize;
    let start = from as usize;
    if start >= capacity {
        ThrowArrayIndexOutOfBoundsException()
    }
    let dst = data::<i32>(output).add(start);
    match Kotlin_Rust_regexTables.write(ch, dst, capacity - start) {
        Some(n) => n as i32,
        None => ThrowArrayIndexOutOfBoundsException(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sparse_page_search_matches_full_binary_search() {
        let keys = [0xc0, 0xc1, 0xff, 0x100, 0x310, 0x311];
        let offsets = [0u16, 3, 4, 4, 6];
        let index = Index {
            keys: keys.as_ptr(),
            offsets: offsets.as_ptr(),
            first: 0xc0,
            last: 0x311,
        };
        for ch in -1..=0x400 {
            assert_eq!(unsafe { index.lookup(ch) }, keys.binary_search(&ch).ok());
        }
    }

    #[test]
    fn decomposition_respects_offset_and_capacity() {
        let keys = [0xe9];
        let offsets = [0u16, 1];
        let index = || Index {
            keys: keys.as_ptr(),
            offsets: offsets.as_ptr(),
            first: 0xe9,
            last: 0xe9,
        };
        let values = [Decomposition {
            units: [0x65, 0x301, 0, 0],
            len: 2,
        }];
        let tables = RegexTables {
            canonical: index(),
            single: index(),
            decomposition: index(),
            classes: ptr::null(),
            decompositions: values.as_ptr(),
        };
        let mut output = [-1; 4];
        unsafe {
            let dst = output.as_mut_ptr().add(1);
            assert_eq!(tables.write(0xe9, dst, 1), None);
            assert_eq!(output, [-1; 4]);
            assert_eq!(tables.write(0xe9, dst, 2), Some(2));
            assert_eq!(tables.write(0x41, dst.add(2), 1), Some(1));
            assert_eq!(output, [-1, 0x65, 0x301, 0x41]);
        }
    }
}
