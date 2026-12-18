/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Formatting Kotlin integer and duration values.

use super::{allocate, chars, encoding::CreateStringFromCString, Kotlin_Rust_latin1Strings, View};
use crate::{arrays::data, KRef};

extern "C" {
    fn snprintf(buffer: *mut u8, size: usize, format: *const core::ffi::c_char, ...) -> i32;
}

extern "C-unwind" {
    fn ThrowIllegalArgumentException() -> !;
}

// Format from the end of the destination. Unsigned magnitude handles MIN
// and the constant divisor lets LLVM use reciprocal multiplication.
#[inline(always)]
fn decimal_len(value: i64) -> usize {
    value.unsigned_abs().max(1).ilog10() as usize + 1 + usize::from(value < 0)
}

#[inline(always)]
unsafe fn write_decimal(value: i64, dst: *mut u8, mut end: usize, latin: bool) {
    let mut magnitude = value.unsigned_abs();
    loop {
        end -= 1;
        let digit = b'0' + (magnitude % 10) as u8;
        if latin {
            *dst.add(end) = digit;
        } else {
            *dst.cast::<u16>().add(end) = u16::from(digit);
        }
        magnitude /= 10;
        if magnitude == 0 {
            break;
        }
    }
    if value < 0 {
        if latin {
            *dst = b'-';
        } else {
            *dst.cast::<u16>() = u16::from(b'-');
        }
    }
}

#[no_mangle]
pub unsafe extern "C" fn Kotlin_StringBuilder_insertInt(
    array: KRef,
    position: i32,
    value: i32,
) -> i32 {
    // The builder reserves eleven units, including the sign of i32::MIN.
    let len = decimal_len(value as i64);
    write_decimal(
        value as i64,
        data::<u16>(array).add(position as usize).cast(),
        len,
        false,
    );
    len as i32
}

unsafe fn decimal_string(value: i64, slot: *mut KRef) -> KRef {
    let len = decimal_len(value);
    let latin = Kotlin_Rust_latin1Strings();
    let result = allocate(latin, len, slot, false);
    write_decimal(value, chars(result), len, latin);
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Byte_toString(value: i8, slot: *mut KRef) -> KRef {
    decimal_string(value as i64, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Short_toString(value: i16, slot: *mut KRef) -> KRef {
    decimal_string(value as i64, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Int_toString(value: i32, slot: *mut KRef) -> KRef {
    decimal_string(value as i64, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Long_toString(value: i64, slot: *mut KRef) -> KRef {
    decimal_string(value, slot)
}

// A signed 64-bit integer occupies at most 64 digits plus its sign.
fn format_radix(value: i64, radix: u32, buffer: &mut [u8; 65]) -> Option<&[u8]> {
    if !(2..=36).contains(&radix) {
        return None;
    }
    let mut digits = buffer.iter_mut().rev();
    let mut magnitude = value.unsigned_abs();
    loop {
        let digit = (magnitude % radix as u64) as u8;
        *digits.next()? = if digit < 10 {
            b'0' + digit
        } else {
            b'a' + (digit - 10)
        };
        magnitude /= radix as u64;
        if magnitude == 0 {
            break;
        }
    }
    if value < 0 {
        *digits.next()? = b'-';
    }
    let start = digits.len();
    buffer.get(start..)
}

unsafe fn radix_string(value: i64, radix: i32, slot: *mut KRef) -> KRef {
    if radix == 10 {
        return decimal_string(value, slot);
    }
    let mut buf = [0; 65];
    let Some(text) = format_radix(value, radix as u32, &mut buf) else {
        ThrowIllegalArgumentException()
    };
    let latin = Kotlin_Rust_latin1Strings();
    let result = allocate(latin, text.len(), slot, false);
    View {
        bytes: text.as_ptr(),
        len: text.len(),
        latin: true,
    }
    .write(chars(result), latin);
    result
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Int_toStringRadix(
    value: i32,
    radix: i32,
    slot: *mut KRef,
) -> KRef {
    radix_string(value as i64, radix, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_Long_toStringRadix(
    value: i64,
    radix: i32,
    slot: *mut KRef,
) -> KRef {
    radix_string(value, radix, slot)
}

#[no_mangle]
pub unsafe extern "C-unwind" fn Kotlin_DurationValue_formatToExactDecimals(
    value: f64,
    decimals: i32,
    slot: *mut KRef,
) -> KRef {
    // Match Kotlin/Native's duration rounding and platform decimal separator.
    // 40 bytes fit the maximum duration with sign, separator and 12 decimals.
    let mut buffer = [0; 40];
    snprintf(
        buffer.as_mut_ptr(),
        buffer.len(),
        c"%.*f".as_ptr(),
        decimals,
        value,
    );
    CreateStringFromCString(buffer.as_ptr(), slot)
}

#[cfg(test)]
mod tests {
    use super::*;

    use crate::ArrayHeader;
    use core::ptr;
    use std::string::{String, ToString};

    #[test]
    fn decimal_insertion_handles_min_and_preserves_surrounding_data() {
        #[repr(C)]
        struct Buffer {
            header: ArrayHeader,
            units: [u16; 13],
        }
        for i in [i32::MIN, -100, -1, 0, 9, 10, 99, 100, i32::MAX] {
            let mut array = Buffer {
                header: ArrayHeader {
                    type_info_or_meta: ptr::null_mut(),
                    count: 13,
                },
                units: [0xffff; 13],
            };
            let n =
                unsafe { Kotlin_StringBuilder_insertInt(ptr::from_mut(&mut array).cast(), 1, i) }
                    as usize;
            assert_eq!(
                String::from_utf16(&array.units[1..=n]).unwrap(),
                i.to_string()
            );
            assert_eq!(array.units[0], 0xffff);
            assert_eq!(array.units[n + 1], 0xffff);
        }
    }

    #[test]
    fn decimal_writes_all_long_values_without_a_terminator() {
        for value in [
            i64::MIN,
            -9_999_999_999,
            -1,
            0,
            1,
            10,
            999_999_999,
            i64::MAX,
        ] {
            let expected = value.to_string();
            let len = decimal_len(value);
            let mut narrow = [0xffu8; 21];
            let mut wide = [0xffffu16; 21];
            unsafe {
                write_decimal(value, narrow.as_mut_ptr(), len, true);
                write_decimal(value, wide.as_mut_ptr().cast(), len, false);
            }
            assert_eq!(&narrow[..len], expected.as_bytes());
            assert_eq!(String::from_utf16(&wide[..len]).unwrap(), expected);
            assert_eq!(narrow[len], 0xff);
            assert_eq!(wide[len], 0xffff);
        }
    }

    #[test]
    fn radix_covers_binary_minimum_and_lowercase_digits() {
        let mut buf = [0; 65];
        for value in [i64::MIN, -1, 0, 1, 35, i64::MAX] {
            for radix in 2..=36 {
                let digits = format_radix(value, radix, &mut buf).unwrap();
                let text = core::str::from_utf8(digits).unwrap();
                assert_eq!(i64::from_str_radix(text, radix), Ok(value));
            }
        }
        assert_eq!(format_radix(35, 36, &mut buf), Some(&b"z"[..]));
        assert_eq!(format_radix(42, 1, &mut buf), None);
        assert_eq!(format_radix(0, 37, &mut buf), None);
    }
}
