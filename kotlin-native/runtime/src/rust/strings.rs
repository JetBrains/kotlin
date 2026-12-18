/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! KString.h stores both encodings as a CharArray, with the hash in the
//! ArrayHeader's tail padding and a flag word at the start of the payload.
//! String operations index UTF-16 code units, including unpaired surrogates.
//! A view borrows its input for one call. The caller roots the immutable
//! string and the collector does not relocate it during allocation.

mod encoding;
mod format;
mod polyhash;
#[cfg(test)]
pub(crate) mod properties;

use crate::{
    arrays::{count, data, return_ref, ThrowArrayIndexOutOfBoundsException},
    memory::{allocate_array, Kotlin_Any_getTypeInfo},
    ArrayHeader, KRef,
};
use core::{
    mem::size_of,
    ptr,
    sync::atomic::{AtomicI32, AtomicU16, Ordering::Relaxed},
};

const HASH_IS_ZERO: u16 = 1;
const ODD: u16 = 2;
const LATIN1: u16 = 1 << 12;

extern "C" {
    static theStringTypeInfo: *const u8;
    fn Kotlin_Rust_latin1Strings() -> bool;
    fn calloc(count: usize, size: usize) -> *mut u8;
    fn memchr(s: *const u8, value: i32, size: usize) -> *const u8;
    fn memcmp(a: *const u8, b: *const u8, size: usize) -> i32;
}

extern "C-unwind" {
    fn TheEmptyString(slot: *mut KRef) -> KRef;
    fn ThrowOutOfMemoryError() -> !;
    #[cfg(not(test))]
    fn ThrowIllegalStateExceptionWithMessage(message: KRef) -> !;
}

#[cfg(not(test))]
#[cold]
pub(crate) unsafe fn throw_illegal_state(message: &[u8]) -> ! {
    let Ok(len) = u32::try_from(message.len()) else {
        ThrowOutOfMemoryError()
    };
    crate::memory::with_object_slot(|slot| {
        let string = encoding::CreateStringFromUtf8(message.as_ptr(), len, slot);
        ThrowIllegalStateExceptionWithMessage(string)
    })
}

#[inline(always)]
unsafe fn chars(string: KRef) -> *mut u8 {
    data::<u8>(string).add(2)
}

#[inline(always)]
unsafe fn flags<'a>(string: KRef) -> &'a AtomicU16 {
    AtomicU16::from_ptr(data(string))
}

#[inline(always)]
unsafe fn hash<'a>(string: KRef) -> &'a AtomicI32 {
    AtomicI32::from_ptr(data::<i32>(string).sub(1))
}

#[derive(Clone, Copy)]
struct View {
    bytes: *const u8,
    len: usize,
    latin: bool,
}

impl View {
    #[inline(always)]
    unsafe fn of(string: KRef) -> Self {
        Self::from_flags(string, flags(string).load(Relaxed))
    }

    #[inline(always)]
    unsafe fn from_flags(string: KRef, f: u16) -> Self {
        let latin = f & LATIN1 != 0;
        let units = count(string) as usize - 1;
        let len = if latin {
            units * 2 - usize::from(f & ODD != 0)
        } else {
            units
        };
        Self {
            bytes: chars(string),
            len,
            latin,
        }
    }

    #[inline(always)]
    fn byte_len(self, units: usize) -> usize {
        if self.latin {
            units
        } else {
            units * 2
        }
    }

    #[inline(always)]
    unsafe fn part(self, start: usize, len: usize) -> Self {
        Self {
            bytes: self.bytes.add(self.byte_len(start)),
            len,
            latin: self.latin,
        }
    }

    #[inline(always)]
    unsafe fn get(self, index: usize) -> u16 {
        if self.latin {
            *self.bytes.add(index) as u16
        } else {
            *self.bytes.cast::<u16>().add(index)
        }
    }

    // The destination is either equally wide or wider than the source.
    #[inline]
    unsafe fn write(self, dst: *mut u8, latin: bool) {
        if self.latin && !latin {
            for i in 0..self.len {
                *dst.cast::<u16>().add(i) = *self.bytes.add(i) as u16;
            }
        } else {
            ptr::copy_nonoverlapping(self.bytes, dst, self.byte_len(self.len));
        }
    }

    #[inline]
    unsafe fn equals(self, rhs: Self) -> bool {
        if self.len != rhs.len {
            return false;
        }
        if self.latin == rhs.latin {
            memcmp(self.bytes, rhs.bytes, self.byte_len(self.len)) == 0
        } else {
            (0..self.len).all(|i| self.get(i) == rhs.get(i))
        }
    }

    #[inline]
    unsafe fn find(self, ch: u16, start: usize) -> Option<usize> {
        if start >= self.len {
            return None;
        }
        if self.latin {
            if ch > 255 {
                return None;
            }
            let found = memchr(self.bytes.add(start), ch as i32, self.len - start);
            if found.is_null() {
                None
            } else {
                Some(found.offset_from(self.bytes) as usize)
            }
        } else {
            self.part(start, self.len - start)
                .scan::<false>(ch)
                .map(|pos| start + pos)
        }
    }

    // Test a word's lanes for equality in parallel. XOR with a repeated
    // needle reduces the problem to detecting a zero byte or halfword.
    #[inline(always)]
    unsafe fn scan<const BACKWARDS: bool>(self, ch: u16) -> Option<usize> {
        if self.latin && ch > 255 {
            return None;
        }
        let (ones, high, lanes) = if self.latin {
            (0x0101_0101_0101_0101u64, 0x8080_8080_8080_8080u64, 8)
        } else {
            (0x0001_0001_0001_0001u64, 0x8000_8000_8000_8000u64, 4)
        };
        let needle = ones * u64::from(ch);
        let mut start = 0;
        let mut end = self.len;
        // Narrow two UTF-16 comparisons to one nibble per code unit.
        // On little-endian NEON the least significant set bit identifies
        // the first match, with no second pass over the matching block.
        #[cfg(all(
            target_arch = "aarch64",
            target_feature = "neon",
            target_endian = "little"
        ))]
        if !BACKWARDS && !self.latin {
            use core::arch::aarch64::*;

            let needle = vdupq_n_u16(ch);
            while start + 16 <= end {
                let p = self.bytes.cast::<u16>().add(start);
                let lo = vreinterpretq_u8_u16(vceqq_u16(vld1q_u16(p), needle));
                let hi = vreinterpretq_u8_u16(vceqq_u16(vld1q_u16(p.add(8)), needle));
                let bytes = vuzp1q_u8(lo, hi);
                let bits = vshrn_n_u16::<4>(vreinterpretq_u16_u8(bytes));
                let mask = vget_lane_u64::<0>(vreinterpret_u64_u8(bits));
                if mask != 0 {
                    return Some(start + (mask.trailing_zeros() / 4) as usize);
                }
                start += 16;
            }
        }
        while end - start >= lanes {
            let at = if BACKWARDS { end - lanes } else { start };
            let word = self
                .bytes
                .add(self.byte_len(at))
                .cast::<u64>()
                .read_unaligned()
                ^ needle;
            if word.wrapping_sub(ones) & !word & high != 0 {
                break;
            }
            if BACKWARDS {
                end -= lanes;
            } else {
                start += lanes;
            }
        }
        if BACKWARDS {
            (start..end).rev().find(|&i| self.get(i) == ch)
        } else {
            (start..end).find(|&i| self.get(i) == ch)
        }
    }

    // A lane is a candidate only if both endpoints match. The two-unit
    // specialization needs no verification and no interior loads.
    #[cfg(all(
        target_arch = "aarch64",
        target_feature = "neon",
        target_endian = "little"
    ))]
    #[inline]
    unsafe fn find_short<const PAIR: bool>(
        self,
        pattern: Self,
        first: u16,
        last: u16,
        mut i: usize,
    ) -> i32 {
        use core::arch::aarch64::*;

        let offset = if PAIR { 1 } else { pattern.len - 1 };
        let end = self.len - offset;
        if i >= end || (self.latin && (first | last) > 255) {
            return -1;
        }

        let matches = |at: usize| PAIR || (1..offset).all(|j| self.get(at + j) == pattern.get(j));

        // For a pair the first matching lane is the result. Otherwise keep
        // one bit per lane and verify each interior in address order.
        let check = |start: usize, mask: u64, bits: u32| {
            if PAIR {
                return (mask != 0).then(|| start + (mask.trailing_zeros() / bits) as usize);
            }
            let lanes = if bits == 4 {
                0x1111_1111_1111_1111
            } else {
                0x0101_0101_0101_0101
            };
            let mut candidates = mask & lanes;
            while candidates != 0 {
                let at = start + (candidates.trailing_zeros() / bits) as usize;
                if matches(at) {
                    return Some(at);
                }
                candidates &= candidates - 1;
            }
            None
        };

        // 'end' excludes the final offset units, so both vector loads fit.
        if self.latin {
            let a = vdupq_n_u8(first as u8);
            let b = vdupq_n_u8(last as u8);
            while i + 16 <= end {
                let p = self.bytes.add(i);
                let left = vceqq_u8(vld1q_u8(p), a);
                let right = vceqq_u8(vld1q_u8(p.add(offset)), b);
                // Keep four bits per byte, in increasing address order.
                let pairs = vreinterpretq_u16_u8(vandq_u8(left, right));
                let mask = vget_lane_u64::<0>(vreinterpret_u64_u8(vshrn_n_u16::<4>(pairs)));
                if let Some(at) = check(i, mask, 4) {
                    return at as i32;
                }
                i += 16;
            }
        } else {
            let a = vdupq_n_u16(first);
            let b = vdupq_n_u16(last);
            while i + 8 <= end {
                let p = self.bytes.cast::<u16>().add(i);
                let left = vceqq_u16(vld1q_u16(p), a);
                let right = vceqq_u16(vld1q_u16(p.add(offset)), b);
                let matched = vreinterpret_u64_u8(vmovn_u16(vandq_u16(left, right)));
                let mask = vget_lane_u64::<0>(matched);
                if let Some(at) = check(i, mask, 8) {
                    return at as i32;
                }
                i += 8;
            }
        }

        while i < end {
            if self.get(i) == first && self.get(i + offset) == last && matches(i) {
                return i as i32;
            }
            i += 1;
        }
        -1
    }

    unsafe fn find_string(self, pattern: Self, start: usize) -> i32 {
        if pattern.len == 0 {
            return start.min(self.len) as i32;
        }
        if pattern.len > self.len {
            return -1;
        }

        let first = pattern.get(0);
        if pattern.len == 1 {
            return self.find(first, start).map_or(-1, |i| i as i32);
        }
        let last = pattern.get(pattern.len - 1);
        #[cfg(all(
            target_arch = "aarch64",
            target_feature = "neon",
            target_endian = "little"
        ))]
        // Bound scalar verification when many candidates share both ends.
        // Beyond eight units the general search wins on near-matches.
        if pattern.len <= 8 {
            return if pattern.len == 2 {
                self.find_short::<true>(pattern, first, last, start)
            } else {
                self.find_short::<false>(pattern, first, last, start)
            };
        }
        // For a leading run ("aaaaab"), anchor on the different suffix
        // instead of repeatedly verifying the same partial match.
        let anchor = if pattern.len > 2
            && last != first
            && (pattern.get(1) == first || pattern.get(pattern.len - 2) == first)
        {
            pattern.len - 1
        } else {
            0
        };
        let needle = pattern.get(anchor);
        let mut next = start;
        let possible = self.part(anchor, self.len - pattern.len + 1);
        while next < possible.len {
            let i = if possible.get(next) == needle {
                next
            } else if let Some(i) = possible.find(needle, next + 1) {
                i
            } else {
                break;
            };
            if self.get(i) == first
                && self.get(i + pattern.len - 1) == last
                && self.part(i, pattern.len).equals(pattern)
            {
                return i as i32;
            }
            next = i + 1;
        }
        -1
    }
}

#[inline]
unsafe fn allocate(latin: bool, len: usize, slot: *mut KRef, permanent: bool) -> KRef {
    if !permanent && len == 0 {
        return TheEmptyString(slot);
    }
    let count = if latin { len.div_ceil(2) } else { len } + 1;
    if count > i32::MAX as usize || len > i32::MAX as usize {
        ThrowOutOfMemoryError()
    }
    let object = if permanent {
        // Called in native thread state. Permanent objects are off-heap and tagged.
        let result = calloc(1, size_of::<ArrayHeader>() + count * 2);
        if result.is_null() {
            ThrowOutOfMemoryError()
        }
        let header = result.cast::<ArrayHeader>();
        (*header).type_info_or_meta = theStringTypeInfo.cast_mut().map_addr(|p| p | 1);
        (*header).count = count as u32;
        result
    } else {
        allocate_array(theStringTypeInfo, count as u32, slot)
    };
    let encoding = if latin {
        LATIN1 | if len % 2 == 1 { ODD } else { 0 }
    } else {
        0
    };
    flags(object).store(encoding, Relaxed);
    object
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateUninitializedString(
    encoding: u8,
    len: u32,
    slot: *mut KRef,
) -> KRef {
    allocate(encoding == 1, len as usize, slot, false)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn CreateStringFromUtf16(
    src: *const u16,
    len: u32,
    slot: *mut KRef,
) -> KRef {
    if src.is_null() {
        return return_ref(slot, ptr::null_mut());
    }
    let result = allocate(false, len as usize, slot, false);
    ptr::copy_nonoverlapping(src, chars(result).cast(), len as usize);
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn ConvertStringToUtf16(string: KRef, slot: *mut KRef) -> KRef {
    let source = View::of(string);
    if !source.latin {
        return return_ref(slot, string);
    }
    let result = allocate(false, source.len, slot, false);
    source.write(chars(result), false);
    result
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_getStringLength(string: KRef) -> i32 {
    View::of(string).len as i32
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Arrays_getStringAddressOfElement(
    string: KRef,
    index: i32,
) -> *const u8 {
    let view = View::of(string);
    if index as usize >= view.len {
        ThrowArrayIndexOutOfBoundsException()
    }
    view.bytes.add(view.byte_len(index as usize))
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_get(string: KRef, index: i32) -> u16 {
    let view = View::of(string);
    if index as usize >= view.len {
        ThrowArrayIndexOutOfBoundsException()
    }
    view.get(index as usize)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_replace(
    string: KRef,
    old: u16,
    new: u16,
    slot: *mut KRef,
) -> KRef {
    let source = View::of(string);
    if source.latin && old > 255 {
        return return_ref(slot, string);
    }
    let latin = source.latin && new <= 255;
    let result = allocate(latin, source.len, slot, false);
    let dst = chars(result);
    for i in 0..source.len {
        let ch = source.get(i);
        let out = if ch == old { new } else { ch };
        if latin {
            *dst.add(i) = out as u8;
        } else {
            *dst.cast::<u16>().add(i) = out;
        }
    }
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_plusImpl(
    left: KRef,
    right: KRef,
    slot: *mut KRef,
) -> KRef {
    let a = View::of(left);
    let b = View::of(right);
    if Kotlin_Rust_latin1Strings() {
        if a.len == 0 {
            return return_ref(slot, right);
        }
        if b.len == 0 {
            return return_ref(slot, left);
        }
    }
    let latin = a.latin && b.latin;
    let result = allocate(latin, a.len + b.len, slot, false);
    let dst = chars(result);
    a.write(dst, latin);
    b.write(dst.add(if latin { a.len } else { a.len * 2 }), latin);
    result
}

// Two words at each end cover up to 32 bytes. Below 16 bytes the inner
// offsets clamp to the opposite end. All four loads stay in bounds, and
// common short strings need neither a libc call nor a branch per size class.
#[inline(always)]
fn short_words(len: usize) -> Option<[usize; 4]> {
    if !(8..=32).contains(&len) {
        return None;
    }
    let last = len - 8;
    let inner = last.min(8);
    Some([0, inner, last - inner, last])
}

// The substring destination is new. Overlapping word stores always write
// the same bytes and never touch the header or Latin-1 padding.
#[inline]
unsafe fn copy_substring(src: *const u8, dst: *mut u8, len: usize) {
    if let Some(offsets) = short_words(len) {
        for i in offsets {
            let word = src.add(i).cast::<u64>().read_unaligned();
            dst.add(i).cast::<u64>().write_unaligned(word);
        }
    } else {
        ptr::copy_nonoverlapping(src, dst, len);
    }
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_String_subSequence(
    string: KRef,
    start: i32,
    end: i32,
    slot: *mut KRef,
) -> KRef {
    let source = View::of(string);
    if start < 0 || start > end || end as usize > source.len {
        ThrowArrayIndexOutOfBoundsException()
    }
    let part = source.part(start as usize, (end - start) as usize);
    let result = allocate(part.latin, part.len, slot, false);
    copy_substring(part.bytes, chars(result), part.byte_len(part.len));
    result
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_compareTo(left: KRef, right: KRef) -> i32 {
    let a = View::of(left);
    let b = View::of(right);
    let n = a.len.min(b.len);
    if a.latin && b.latin {
        let cmp = memcmp(a.bytes, b.bytes, n);
        if cmp != 0 {
            return cmp.signum();
        }
    } else {
        // Compare equal-width prefixes in 32-unit blocks. The first
        // mismatch still needs code-unit ordering, not byte ordering.
        let mut start = 0;
        if !a.latin && !b.latin {
            while start + 32 <= n {
                let pa = a.bytes.add(2 * start).cast::<u128>();
                let pb = b.bytes.add(2 * start).cast::<u128>();
                let mut mismatch = 0;
                for i in 0..4 {
                    mismatch |= pa.add(i).read_unaligned() ^ pb.add(i).read_unaligned();
                }
                if mismatch != 0 {
                    break;
                }
                start += 32;
            }
        }
        for i in start..n {
            let lhs = a.get(i);
            let rhs = b.get(i);
            if lhs != rhs {
                return lhs.cmp(&rhs) as i32;
            }
        }
    }
    a.len.cmp(&b.len) as i32
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_equals(left: KRef, right: KRef) -> bool {
    if left == right {
        return true;
    }
    if right.is_null() || Kotlin_Any_getTypeInfo(right) != theStringTypeInfo {
        return false;
    }
    content_equals(left, right)
}

#[inline]
unsafe fn content_equals(left: KRef, right: KRef) -> bool {
    let ha = hash(left).load(Relaxed);
    if ha != 0 {
        let hb = hash(right).load(Relaxed);
        if hb != 0 && ha != hb {
            return false;
        }
    }

    // Same encoding: compare packed counts and padding directly. No need
    // to decode two lengths and convert them back to a byte count.
    let a = flags(left).load(Relaxed);
    let b = flags(right).load(Relaxed);
    if (a ^ b) & LATIN1 != 0 {
        return View::from_flags(left, a).equals(View::from_flags(right, b));
    }
    if count(left) != count(right) || (a ^ b) & ODD != 0 {
        return false;
    }
    let bytes = (count(left) as usize - 1) * 2 - usize::from(a & ODD != 0);
    let left = chars(left);
    let right = chars(right);
    if let Some(offsets) = short_words(bytes) {
        let mut difference = 0;
        for i in offsets {
            let a = left.add(i).cast::<u64>().read_unaligned();
            let b = right.add(i).cast::<u64>().read_unaligned();
            difference |= a ^ b;
        }
        return difference == 0;
    }
    memcmp(left, right, bytes) == 0
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_unsafeRangeEquals(
    left: KRef,
    from: i32,
    right: KRef,
    to: i32,
    len: i32,
) -> bool {
    len == 0
        || View::of(left)
            .part(from as usize, len as usize)
            .equals(View::of(right).part(to as usize, len as usize))
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_hashCode(string: KRef) -> i32 {
    let cached = hash(string).load(Relaxed);
    if cached != 0 {
        return cached;
    }
    let f = flags(string).load(Relaxed);
    let view = View::from_flags(string, f);
    if f & HASH_IS_ZERO != 0 || view.len == 0 {
        return 0;
    }
    // The two cache entries are mutually exclusive and never need to be
    // observed together. Concurrent writers compute the same value.
    let result = polyhash::compute(view);
    if result == 0 {
        flags(string).fetch_or(HASH_IS_ZERO, Relaxed);
    } else {
        hash(string).store(result, Relaxed);
    }
    result
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_indexOfChar(string: KRef, ch: u16, from: i32) -> i32 {
    View::of(string)
        .find(ch, from.max(0) as usize)
        .map_or(-1, |index| index as i32)
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_lastIndexOfChar(string: KRef, ch: u16, from: i32) -> i32 {
    if from < 0 {
        return -1;
    }
    let source = View::of(string);
    let end = source.len.min(from as usize + 1);
    source
        .part(0, end)
        .scan::<true>(ch)
        .map_or(-1, |index| index as i32)
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_indexOfString(
    string: KRef,
    pattern: KRef,
    from: i32,
) -> i32 {
    View::of(string).find_string(View::of(pattern), from.max(0) as usize)
}

#[no_mangle]
pub extern "C" fn Kotlin_Char_isISOControl(ch: u16) -> bool {
    ch <= 0x1f || (0x7f..=0x9f).contains(&ch)
}

#[no_mangle]
pub extern "C" fn Kotlin_Char_isHighSurrogate(ch: u16) -> bool {
    ch & 0xfc00 == 0xd800
}

#[no_mangle]
pub extern "C" fn Kotlin_Char_isLowSurrogate(ch: u16) -> bool {
    ch & 0xfc00 == 0xdc00
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_StringBuilder_insertString(
    array: KRef,
    offset: i32,
    string: KRef,
    start: i32,
    len: i32,
) -> i32 {
    let source = View::of(string).part(start as usize, len as usize);
    source.write(data::<u16>(array).add(offset as usize).cast(), false);
    len
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_String_toCharArray(
    string: KRef,
    array: KRef,
    offset: i32,
    start: i32,
    len: i32,
    slot: *mut KRef,
) -> KRef {
    Kotlin_StringBuilder_insertString(array, offset, string, start, len);
    return_ref(slot, array)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Interop_pinnable(object: KRef, slot: *mut KRef) -> KRef {
    if !object.is_null() && Kotlin_Any_getTypeInfo(object) == theStringTypeInfo {
        ConvertStringToUtf16(object, slot)
    } else {
        return_ref(slot, object)
    }
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Char_toString(value: u16, slot: *mut KRef) -> KRef {
    CreateStringFromUtf16(&value, 1, slot)
}

#[cfg(test)]
fn latin(bytes: &[u8]) -> View {
    View {
        bytes: bytes.as_ptr(),
        len: bytes.len(),
        latin: true,
    }
}

#[cfg(test)]
fn wide(units: &[u16]) -> View {
    View {
        bytes: units.as_ptr().cast(),
        len: units.len(),
        latin: false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    use std::{vec, vec::Vec};

    #[test]
    fn search_uses_utf16_indices_for_mixed_encodings() {
        let units: Vec<_> = "🌊ééa".encode_utf16().collect();
        let text = wide(&units);
        unsafe {
            assert_eq!(text.find_string(latin(&[233, 97]), 0), 3);
            assert_eq!(text.find_string(latin(&[233]), 4), -1);
            assert_eq!(text.find_string(latin(&[]), 100), 5);
            assert_eq!(text.find_string(wide(&[units[1]]), 0), 1);
            assert_eq!(latin(b"abc").find_string(wide(&[98, 99]), 0), 1);
            assert_eq!(latin(b"abc").find_string(wide(&[0x162]), 0), -1);
            assert!(text.part(2, 2).equals(latin(&[233, 233])));
        }
    }

    #[test]
    fn word_search_checks_all_lanes_and_tails() {
        for len in 1..=35 {
            for at in 0..len {
                let mut bytes = vec![0x80; len];
                let mut words = vec![0xd800; len];
                bytes[at] = 0xff;
                words[at] = 0xffff;
                unsafe {
                    assert_eq!(latin(&bytes).scan::<true>(0xff), Some(at));
                    assert_eq!(wide(&words).scan::<true>(0xffff), Some(at));
                    assert_eq!(wide(&words).find(0xffff, 0), Some(at));
                    assert_eq!(wide(&words).find(0xffff, at + 1), None);
                    assert_eq!(latin(&bytes).scan::<true>(0x1ff), None);
                }
            }
        }
        unsafe {
            assert_eq!(latin(b"xxxxxxxxxy").find_string(latin(b"xxxxy"), 2), 5);
            assert_eq!(latin(b"abababac").find_string(latin(b"abac"), 2), 4);
        }
    }

    #[test]
    fn pair_search_checks_every_lane_start_and_tail() {
        for len in 2..=36 {
            for at in 0..len - 1 {
                // A rare first unit, a rare second unit and overlapping matches.
                let mut bytes = vec![0xff; len];
                bytes[at] = 0;
                let units: Vec<_> = bytes.iter().copied().map(u16::from).collect();
                for pair in [[0, 0xff], [0xff, 0], [0xff, 0xff], [0, 0]] {
                    let pattern = pair.map(u16::from);
                    for start in 0..=len + 1 {
                        let expected = bytes
                            .windows(2)
                            .enumerate()
                            .skip(start)
                            .find(|(_, w)| *w == pair)
                            .map_or(-1, |(i, _)| i as i32);
                        for haystack in [latin(&bytes), wide(&units)] {
                            for needle in [latin(&pair), wide(&pattern)] {
                                let actual = unsafe { haystack.find_string(needle, start) };
                                assert_eq!(actual, expected, "{len} {at} {start} {pair:?}");
                            }
                        }
                    }
                }
            }
        }
    }

    #[test]
    fn short_search_verifies_interiors_in_candidate_order() {
        // Every position but one is a plausible endpoint. Include starts
        // inside old matches and the transition to the general search.
        for len in 3..=17 {
            let mut pattern = vec![b'a'; len];
            pattern[len / 2] = 0xff;
            let words: Vec<_> = pattern.iter().copied().map(u16::from).collect();
            for at in 0..=33 {
                let mut bytes = vec![b'a'; at + len + at % 3];
                bytes[at + len / 2] = 0xff;
                let units: Vec<_> = bytes.iter().copied().map(u16::from).collect();
                for start in [0, at / 2, at, at + 1, bytes.len() + 1] {
                    let expected = if start <= at { at as i32 } else { -1 };
                    for text in [latin(&bytes), wide(&units)] {
                        for query in [latin(&pattern), wide(&words)] {
                            let got = unsafe { text.find_string(query, start) };
                            assert_eq!(got, expected, "{len} {at} {start}");
                        }
                    }
                }
            }
        }
        let mut units = [0xffu16; 64];
        units[32] = 0xd8ff;
        let needle = [0xff, 0xd8ff, 0xff];
        unsafe {
            assert_eq!(wide(&units).find_string(wide(&needle), 0), 31);
            assert_eq!(latin(&[0xff; 64]).find_string(wide(&needle), 0), -1);
            assert_eq!(wide(&units).find_string(latin(&[0xff; 3]), 30), 33);
        }
    }

    #[test]
    fn pair_search_preserves_full_code_units() {
        let mut units = [0xd800; 34];
        units[8] = 0xdc00;
        units[32] = 0xdc00;
        unsafe {
            let text = wide(&units);
            let pair = [0xd800, 0xdc00];
            assert_eq!(text.find_string(wide(&pair), 0), 7);
            assert_eq!(text.find_string(wide(&pair), 8), 31);
            assert_eq!(text.find_string(wide(&pair), 32), -1);
            assert_eq!(text.find_string(latin(&[0, 0]), 0), -1);
            assert_eq!(latin(&[0; 34]).find_string(wide(&pair), 0), -1);
            assert_eq!(text.find_string(wide(&pair), i32::MAX as usize), -1);
        }
    }

    #[test]
    fn utf16_block_comparison_orders_by_units() {
        let mut a = [0u64; 20];
        let mut b = [0u64; 20];
        let left: KRef = a.as_mut_ptr().cast();
        let right: KRef = b.as_mut_ptr().cast();
        unsafe {
            (*left.cast::<ArrayHeader>()).count = 66;
            (*right.cast::<ArrayHeader>()).count = 66;
            for i in 0..65 {
                let x = chars(left).cast::<u16>().add(i);
                let y = chars(right).cast::<u16>().add(i);
                *x = 0xff;
                *y = 0x100;
                assert_eq!(Kotlin_String_compareTo(left, right), -1);
                assert_eq!(Kotlin_String_compareTo(right, left), 1);
                *x = *y;
                assert_eq!(Kotlin_String_compareTo(left, right), 0);
            }
        }
    }

    #[test]
    fn substring_copies_preserve_guards_at_all_alignments() {
        let src: [u8; 64] = core::array::from_fn(|i| (3 * i + 1) as u8);
        for len in 0..=48 {
            for offset in 0..16 {
                let mut dst = [0xffu8; 64];
                unsafe {
                    copy_substring(src.as_ptr().add(offset), dst.as_mut_ptr().add(2), len);
                }
                assert_eq!(&dst[2..2 + len], &src[offset..offset + len]);
                assert_eq!(dst[..2], [0xff; 2]);
                assert!(dst[2 + len..].iter().all(|&b| b == 0xff));
            }
        }
    }

    #[test]
    fn short_key_comparisons_cover_every_byte_and_ignore_latin_padding() {
        let mut a = [0u64; 16];
        let mut b = [0u64; 16];
        let left: KRef = a.as_mut_ptr().cast();
        let right: KRef = b.as_mut_ptr().cast();
        unsafe {
            for len in 0usize..=40 {
                for latin in [true, false] {
                    let bytes = if latin { len } else { 2 * len };
                    for s in [left, right] {
                        (*s.cast::<ArrayHeader>()).count = (bytes.div_ceil(2) + 1) as u32;
                        let encoding = if latin { LATIN1 } else { 0 };
                        flags(s).store(encoding | (bytes % 2) as u16 * ODD, Relaxed);
                        chars(s).write_bytes(0, bytes);
                    }
                    flags(left).fetch_or(HASH_IS_ZERO, Relaxed);
                    if bytes % 2 != 0 {
                        *chars(right).add(bytes) = 0xff;
                        flags(right).store(LATIN1, Relaxed);
                        assert!(!content_equals(left, right));
                        flags(right).store(LATIN1 | ODD, Relaxed);
                    }
                    assert!(content_equals(left, right));
                    for i in 0..bytes {
                        *chars(right).add(i) = 0x80;
                        assert!(!content_equals(left, right));
                        *chars(right).add(i) = 0;
                    }
                }
                // Compare equal all-zero content across different encodings.
                (*left.cast::<ArrayHeader>()).count = (len.div_ceil(2) + 1) as u32;
                flags(left).store(LATIN1 | (len % 2) as u16 * ODD, Relaxed);
                assert!(content_equals(left, right));
            }
        }
    }

    #[test]
    fn packed_length_ignores_padding_and_hash_flag() {
        // A 64-bit object, count 3, hash 0, odd Latin1 data with a padding byte.
        let mut bytes = [0u64; 3];
        let string: KRef = bytes.as_mut_ptr().cast();
        unsafe {
            (*string.cast::<ArrayHeader>()).count = 3;
            flags(string).store(LATIN1 | ODD | HASH_IS_ZERO, Relaxed);
            ptr::copy_nonoverlapping(b"abc!".as_ptr(), chars(string), 4);
            assert_eq!(Kotlin_String_getStringLength(string), 3);
            assert_eq!(Kotlin_String_indexOfChar(string, b'!' as u16, -1), -1);
            assert_eq!(
                Kotlin_String_lastIndexOfChar(string, b'c' as u16, i32::MAX),
                2
            );
            assert_eq!(Kotlin_String_get(string, 0), b'a' as u16);
        }
    }
}
