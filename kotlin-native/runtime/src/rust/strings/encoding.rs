/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Conversion between native strings, Kotlin strings and byte or char arrays.

use super::{allocate, chars, Kotlin_Rust_latin1Strings, ThrowOutOfMemoryError, View};
use crate::{
    arrays::{data, return_ref, theByteArrayTypeInfo, ThrowArrayIndexOutOfBoundsException},
    memory::AllocArrayInstance,
    KRef,
};
use core::ptr;

extern "C" {
    fn strlen(s: *const u8) -> usize;
    fn malloc(size: usize) -> *mut u8;
    fn free(ptr: *mut u8);
}

extern "C-unwind" {
    fn ThrowCharacterCodingException() -> !;
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_CString_toKStringFromUtf8Impl(
    src: *const u8,
    slot: *mut KRef,
) -> KRef {
    CreateStringFromCString(src, slot)
}

// Check a machine word at a time without requiring alignment or reading
// past the last code unit at a page boundary.
unsafe fn is_ascii(src: *const u8, len: usize) -> bool {
    let mut i = 0;
    while i + 32 <= len {
        let [a, b, c, d] = src.add(i).cast::<[u64; 4]>().read_unaligned();
        if (a | b | c | d) & 0x8080_8080_8080_8080 != 0 {
            return false;
        }
        i += 32;
    }
    while i + 8 <= len {
        if src.add(i).cast::<u64>().read_unaligned() & 0x8080_8080_8080_8080 != 0 {
            return false;
        }
        i += 8;
    }
    (i..len).all(|j| *src.add(j) < 128)
}

unsafe fn is_latin1(src: *const u16, len: usize) -> bool {
    let mut i = 0;
    while i + 4 <= len {
        if src.add(i).cast::<u64>().read_unaligned() & 0xff00_ff00_ff00_ff00 != 0 {
            return false;
        }
        i += 4;
    }
    (i..len).all(|j| *src.add(j) <= 255)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_unsafeStringFromCharArray(
    array: KRef,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    let src = data::<u16>(array).add(start as usize);
    let len = len as usize;
    let latin = Kotlin_Rust_latin1Strings() && is_latin1(src, len);
    let result = allocate(latin, len, slot, false);
    if latin {
        for i in 0..len {
            *chars(result).add(i) = *src.add(i) as u8;
        }
    } else {
        ptr::copy_nonoverlapping(src, chars(result).cast(), len);
    }
    result
}

// Decode one scalar or consume the maximal malformed prefix. In particular,
// overlong encodings and encoded surrogates must yield one U+FFFD per byte
// while an incomplete sequence such as F0 9F 98 yields a single replacement.
#[inline]
unsafe fn next_scalar(src: *const u8, remaining: usize) -> (Option<u32>, usize) {
    let lead = *src;
    let (width, mut cp) = match lead {
        0x00..=0x7f => return (Some(lead as u32), 1),
        0xc2..=0xdf => (2, (lead & 31) as u32),
        0xe0..=0xef => (3, (lead & 15) as u32),
        0xf0..=0xf4 => (4, (lead & 7) as u32),
        _ => return (None, 1),
    };
    for i in 1..width {
        if i >= remaining {
            return (None, i);
        }
        let next = *src.add(i);
        if next & 0xc0 != 0x80
            || (i == 1
                && match lead {
                    0xe0 => next < 0xa0,
                    0xed => next > 0x9f,
                    0xf0 => next < 0x90,
                    0xf4 => next > 0x8f,
                    _ => false,
                })
        {
            return (None, i);
        }
        cp = cp << 6 | (next & 63) as u32;
    }
    (Some(cp), width)
}

// Size the exact UTF-16 allocation in the first pass, then write directly
// to the result. Check capacity even in the second pass since ByteArray is mutable.
unsafe fn decode_utf8(
    src: *const u8,
    len: usize,
    checked: bool,
    out: *mut u16,
    capacity: usize,
) -> Option<usize> {
    let mut i = 0;
    let mut units = 0;
    while i < len {
        let (cp, width) = next_scalar(src.add(i), len - i);
        i += width;
        let scalar = if checked { cp? } else { cp.unwrap_or(0xfffd) };
        let count = if scalar < 0x10000 { 1 } else { 2 };
        if !out.is_null() {
            if units + count > capacity {
                return None;
            }
            if scalar < 0x10000 {
                *out.add(units) = scalar as u16;
            } else {
                *out.add(units) = 0xd7c0 + (scalar >> 10) as u16;
                *out.add(units + 1) = 0xdc00 + (scalar & 0x3ff) as u16;
            }
        }
        units += count;
    }
    Some(units)
}

unsafe fn from_utf8(
    src: *const u8,
    len: usize,
    checked: bool,
    permanent: bool,
    slot: *mut KRef,
) -> KRef {
    if src.is_null() {
        return return_ref(slot, ptr::null_mut());
    }
    if is_ascii(src, len) {
        let latin = Kotlin_Rust_latin1Strings();
        let result = allocate(latin, len, slot, permanent);
        View {
            bytes: src,
            len,
            latin: true,
        }
        .write(chars(result), latin);
        return result;
    }
    let Some(units) = decode_utf8(src, len, checked, ptr::null_mut(), 0) else {
        ThrowCharacterCodingException()
    };
    let result = allocate(false, units, slot, permanent);
    if decode_utf8(src, len, checked, chars(result).cast(), units) != Some(units) {
        ThrowCharacterCodingException()
    }
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateStringFromUtf8(
    src: *const u8,
    len: u32,
    slot: *mut KRef,
) -> KRef {
    from_utf8(src, len as usize, false, false, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateStringFromUtf8OrThrow(
    src: *const u8,
    len: u32,
    slot: *mut KRef,
) -> KRef {
    from_utf8(src, len as usize, true, false, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_ByteArray_unsafeStringFromUtf8(
    array: KRef,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    from_utf8(
        data::<u8>(array).add(start as usize),
        len as usize,
        false,
        false,
        slot,
    )
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_ByteArray_unsafeStringFromUtf8OrThrow(
    array: KRef,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    from_utf8(
        data::<u8>(array).add(start as usize),
        len as usize,
        true,
        false,
        slot,
    )
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateStringFromCString(src: *const u8, slot: *mut KRef) -> KRef {
    if src.is_null() {
        return return_ref(slot, ptr::null_mut());
    }
    from_utf8(src, strlen(src), false, false, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreatePermanentStringFromCString(src: *const u8) -> KRef {
    from_utf8(src, strlen(src), false, true, ptr::null_mut())
}

#[no_mangle]
pub unsafe extern "C" fn FreePermanentStringForTests(header: KRef) {
    free(header);
}

// Two passes avoid the temporary std::string and its potentially repeated
// reallocations. A null destination asks for the exact encoded byte count.
unsafe fn encode_utf8(source: View, checked: bool, out: *mut u8) -> Option<usize> {
    if source.latin && is_ascii(source.bytes, source.len) {
        if !out.is_null() {
            ptr::copy_nonoverlapping(source.bytes, out, source.len);
        }
        return Some(source.len);
    }
    let mut len = 0;
    let units = (0..source.len).map(|i| source.get(i));
    for scalar in char::decode_utf16(units) {
        let ch = if checked {
            scalar.ok()?
        } else {
            scalar.unwrap_or(char::REPLACEMENT_CHARACTER)
        };
        if !out.is_null() {
            let dst = out.add(len);
            let mut buffer = [0; 4];
            let encoded = ch.encode_utf8(&mut buffer);
            // Give LLVM constant copy sizes for these short unaligned writes.
            match encoded.len() {
                1 => *dst = buffer[0],
                2 => ptr::copy_nonoverlapping(buffer.as_ptr(), dst, 2),
                3 => ptr::copy_nonoverlapping(buffer.as_ptr(), dst, 3),
                _ => ptr::copy_nonoverlapping(buffer.as_ptr(), dst, 4),
            }
        }
        len += ch.len_utf8();
    }
    Some(len)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Rust_encodeUtf8(
    string: KRef,
    start: usize,
    len: usize,
    checked: bool,
    dst: *mut u8,
) -> usize {
    let source = View::of(string);
    if start > source.len || (len != usize::MAX && len > source.len - start) {
        ThrowArrayIndexOutOfBoundsException()
    }
    let size = if len == usize::MAX {
        source.len - start
    } else {
        len
    };
    match encode_utf8(source.part(start, size), checked, dst) {
        Some(n) => n,
        None => ThrowCharacterCodingException(),
    }
}

unsafe fn to_utf8(string: KRef, start: i32, len: i32, checked: bool, slot: *mut KRef) -> KRef {
    let start = start as usize;
    let len = len as usize;
    let source = View::of(string);
    if start > source.len || len > source.len - start {
        ThrowArrayIndexOutOfBoundsException()
    }
    let source = source.part(start, len);
    if source.latin && is_ascii(source.bytes, len) {
        let result = AllocArrayInstance(theByteArrayTypeInfo, len as i32, slot);
        ptr::copy_nonoverlapping(source.bytes, data(result), len);
        return result;
    }
    let Some(bytes) = encode_utf8(source, checked, ptr::null_mut()) else {
        ThrowCharacterCodingException()
    };
    if bytes > i32::MAX as usize {
        ThrowOutOfMemoryError()
    }
    let result = AllocArrayInstance(theByteArrayTypeInfo, bytes as i32, slot);
    if encode_utf8(source, checked, data(result)).is_none() {
        ThrowCharacterCodingException()
    }
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_unsafeStringToUtf8(
    string: KRef,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    to_utf8(string, start, len, false, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_unsafeStringToUtf8OrThrow(
    string: KRef,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    to_utf8(string, start, len, true, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateCStringFromString(string: KRef) -> *mut u8 {
    if string.is_null() {
        return ptr::null_mut();
    }
    let len = Kotlin_Rust_encodeUtf8(string, 0, usize::MAX, false, ptr::null_mut());
    let result = malloc(len + 1);
    if result.is_null() {
        ThrowOutOfMemoryError()
    }
    Kotlin_Rust_encodeUtf8(string, 0, usize::MAX, false, result);
    *result.add(len) = 0;
    result
}

#[no_mangle]
pub unsafe extern "C" fn DisposeCString(string: *mut u8) {
    free(string)
}

#[cfg(test)]
pub(super) mod tests {
    use super::*;

    use super::super::{latin, wide};
    use std::{string::String, vec, vec::Vec};

    pub(in crate::strings) fn assert_decode(bytes: &[u8]) {
        let expected: Vec<_> = String::from_utf8_lossy(bytes).encode_utf16().collect();
        let mut units = vec![0; expected.len()];
        unsafe {
            let n = decode_utf8(bytes.as_ptr(), bytes.len(), false, ptr::null_mut(), 0);
            assert_eq!(n, Some(expected.len()));
            assert_eq!(
                decode_utf8(
                    bytes.as_ptr(),
                    bytes.len(),
                    false,
                    units.as_mut_ptr(),
                    units.len()
                ),
                n
            );
            assert_eq!(units, expected);
            if !units.is_empty() {
                let capacity = units.len() - 1;
                units[capacity] = 0xfeed;
                let short = decode_utf8(
                    bytes.as_ptr(),
                    bytes.len(),
                    false,
                    units.as_mut_ptr(),
                    capacity,
                );
                assert_eq!(short, None);
                assert_eq!(units[capacity], 0xfeed);
            }
            let strict = decode_utf8(bytes.as_ptr(), bytes.len(), true, ptr::null_mut(), 0);
            assert_eq!(strict.is_some(), core::str::from_utf8(bytes).is_ok());
        }
    }

    #[test]
    fn decoding_replaces_whole_incomplete_sequences() {
        for input in [
            b"\x00\x7f".as_slice(),
            b"\xff",
            b"\xc0\xaf",
            b"\xe0\x80\x80",
            b"\xed\xa0\x80",
            b"\xf0\x9f\x98",
            b"\xe2\x82-",
            b"\xf4\x90\x80\x80",
            b"\xf4\x8f\xbf\xbf",
            "£öソΣ🌊".as_bytes(),
        ] {
            assert_decode(input);
        }
        let mut short = [42u16];
        unsafe {
            assert_eq!(
                decode_utf8("🌊".as_ptr(), 4, true, short.as_mut_ptr(), 1),
                None
            );
            assert_eq!(short, [42]);
        }
    }

    pub(in crate::strings) fn assert_encode(units: &[u16]) {
        let expected = String::from_utf16_lossy(units);
        let mut bytes = vec![0; expected.len()];
        unsafe {
            assert_eq!(
                encode_utf8(wide(units), true, ptr::null_mut()).is_some(),
                String::from_utf16(units).is_ok()
            );
            assert_eq!(
                encode_utf8(wide(units), false, ptr::null_mut()),
                Some(bytes.len())
            );
            assert_eq!(
                encode_utf8(wide(units), false, bytes.as_mut_ptr()),
                Some(bytes.len())
            );
            assert_eq!(bytes, expected.as_bytes());
        }
    }

    #[test]
    fn encoding_distinguishes_unpaired_surrogates_from_valid_pairs() {
        for units in [
            &[0xd800u16][..],
            &[0xdc00],
            &[0xd800, 65],
            &[0xd83c, 0xdf0a],
            &[0, 255, 256, 2047, 2048],
        ] {
            assert_encode(units);
        }
        let mut bytes = [0; 4];
        unsafe {
            assert_eq!(
                encode_utf8(latin(&[233, 255]), true, bytes.as_mut_ptr()),
                Some(4)
            );
            assert_eq!(bytes, *"éÿ".as_bytes());
        }
    }
}
