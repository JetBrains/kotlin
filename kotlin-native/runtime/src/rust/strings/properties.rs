/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Differential checks against UTF-16 slices. Unpaired surrogates are valid
//! search keys, so a Unicode scalar or UTF-8 byte index is not an oracle here.

use super::*;
use std::{vec, vec::Vec};

// Use aligned, zeroed backing storage with an initially empty hash cache.
// Only call operations that never inspect type metadata or allocate via Kotlin.
fn pack(units: &[u16], wide: bool, padding: u8) -> Vec<u64> {
    let latin = !wide && units.iter().all(|&u| u <= 255);
    let bytes = if latin { units.len() } else { units.len() * 2 };
    let mut storage = vec![0u64; (size_of::<ArrayHeader>() + 2 + bytes).div_ceil(8)];
    let s: KRef = storage.as_mut_ptr().cast();
    unsafe {
        (*s.cast::<ArrayHeader>()).count = (1 + bytes.div_ceil(2)) as u32;
        if latin {
            flags(s).store(LATIN1 | (bytes % 2) as u16 * ODD, Relaxed);
            for (i, &unit) in units.iter().enumerate() {
                *chars(s).add(i) = unit as u8;
            }
            if bytes % 2 == 1 {
                *chars(s).add(bytes) = padding;
            }
        } else {
            ptr::copy_nonoverlapping(units.as_ptr(), chars(s).cast(), units.len());
        }
    }
    storage
}

fn hash_code(units: &[u16]) -> i32 {
    units
        .iter()
        .fold(0i32, |h, &u| h.wrapping_mul(31).wrapping_add(i32::from(u)))
}

// Exercise the substring fast path at variable offsets. Check every byte,
// including the guards on either side of the destination.
const MAX_SPAN: usize = 32;

unsafe fn check_copy(part: View, units: &[u16]) {
    let mut expected = [0xa5; MAX_SPAN * 2 + 2];
    let mut actual = expected;
    for (i, &unit) in units.iter().enumerate() {
        if part.latin {
            expected[1 + i] = unit as u8;
        } else {
            expected[1 + i * 2..3 + i * 2].copy_from_slice(&unit.to_ne_bytes());
        }
    }
    copy_substring(
        part.bytes,
        actual.as_mut_ptr().add(1),
        part.byte_len(part.len),
    );
    assert_eq!(actual, expected);
}

// The first four bytes select representation, range and search origin. The
// rest describes both operands so mutations can preserve exact/near matches.
pub(crate) fn check(data: &[u8]) {
    encoding::tests::assert_decode(data);
    let &[mode, cut, span, origin, ref body @ ..] = data else {
        return;
    };
    let units: Vec<u16> = if mode & 1 == 0 {
        body.iter().map(|&b| b as u16).collect()
    } else {
        body.chunks_exact(2)
            .map(|pair| u16::from_le_bytes([pair[0], pair[1]]))
            .collect()
    };
    encoding::tests::assert_encode(&units);

    // Bound the scalar reference search even on long runs of equal units.
    let len = (span as usize % (MAX_SPAN + 1)).min(units.len());
    let start = cut as usize % (units.len() - len + 1);
    let (text, pattern) = if mode & 8 != 0 {
        units.split_at(units.len() - len)
    } else if mode & 16 != 0 {
        (units.as_slice(), units.as_slice())
    } else {
        (units.as_slice(), &units[start..start + len])
    };
    let mut key = pattern.to_vec();
    if mode & 32 != 0 {
        if let Some(last) = key.last_mut() {
            *last ^= 1;
        }
    }
    let from = match mode >> 6 {
        0 => 0,
        1 => i32::MAX,
        2 => origin as i8 as i32,
        _ => (origin as usize % (text.len() + 1)) as i32,
    };
    let first = (from.max(0) as usize).min(text.len());
    let index = |i: Option<usize>| i.map_or(-1, |v| v as i32);
    let expected = (first..=text.len()).find(|&i| text[i..].starts_with(&key));
    let ch = key.first().copied().unwrap_or(0);
    let forward = (first..text.len()).find(|&i| text[i] == ch);
    let reverse = (0..text.len()).rfind(|&i| i as i32 <= from && text[i] == ch);

    let mut left = pack(text, mode & 2 != 0, 0x55);
    let mut right = pack(&key, mode & 4 != 0, 0xaa);
    let a: KRef = left.as_mut_ptr().cast();
    let b: KRef = right.as_mut_ptr().cast();
    unsafe {
        assert_eq!(content_equals(a, b), text == key);
        for (s, u) in [(a, text), (b, key.as_slice())] {
            let hash = hash_code(u);
            assert_eq!(Kotlin_String_hashCode(s), hash);
            assert_eq!(Kotlin_String_hashCode(s), hash);
            assert_eq!(Kotlin_String_getStringLength(s), u.len() as i32);
        }
        assert_eq!(content_equals(a, b), text == key);
        assert_eq!(Kotlin_String_compareTo(a, b), text.cmp(&key) as i32);
        assert_eq!(Kotlin_String_indexOfString(a, b, from), index(expected));
        assert_eq!(Kotlin_String_indexOfChar(a, ch, from), index(forward));
        assert_eq!(Kotlin_String_lastIndexOfChar(a, ch, from), index(reverse));
        if mode & 8 == 0 {
            let range = &text[start..start + len];
            assert_eq!(
                Kotlin_String_unsafeRangeEquals(a, start as i32, b, 0, len as i32),
                range == &key[..len]
            );
            check_copy(View::of(a).part(start, len), range);
        }
    }
}

#[test]
fn mixed_keys_and_cache_boundaries() {
    check(&[1, 1, 1, 0, 0x3c, 0xd8, 0x0a, 0xdf, 0, 0xd8]);
    check(&[16, 0, 0, 0, 4, 26, 0, 19, 29, 24, 4]); // Hash wraps to zero.
    check(&[8, 0, 2, 0, b'A', b'a', b'B', b'B']); // Same hash, different keys.
    for mode in [0, 2, 4, 6] {
        let mut input = [b'a'; 72];
        input[..4].copy_from_slice(&[mode, 31, 2, 0]);
        input[36] = b'b';
        check(&input);
        input[0] |= 16 | 32;
        check(&input);
    }
}
