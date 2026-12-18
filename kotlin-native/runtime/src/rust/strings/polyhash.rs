/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Kotlin hashes unsigned UTF-16 code units with h = 31*h + c modulo 2^32.
//! Hash interleaved streams in independent lanes using 31^N, then weight
//! the lanes once at the end. Latin-1 needs only zero extension.

#[inline(always)]
fn scalar<T: Copy + Into<u32>>(mut hash: u32, units: &[T]) -> u32 {
    for &unit in units {
        hash = hash.wrapping_mul(31).wrapping_add(unit.into());
    }
    hash
}

const fn weights<const N: usize>() -> [u32; N] {
    let mut powers = [1u32; N];
    let mut i = N;
    while i > 1 {
        i -= 1;
        powers[i - 1] = powers[i].wrapping_mul(31);
    }
    powers
}

// The weight table is read as vectors of WIDTH native u32 lanes. All bit
// patterns must be valid. The caller checks CPU features and only loads
// complete vectors of u8 or u16 units.
unsafe trait Lanes: Copy {
    const WIDTH: usize;
    unsafe fn splat(value: u32) -> Self;
    unsafe fn load<T>(src: *const T) -> Self;
    unsafe fn add_product(self, a: Self, b: Self) -> Self;
    unsafe fn sum(self) -> u32;
}

#[inline(always)]
unsafe fn blocks<V: Lanes, T, const N: usize>(data: &[[T; N]]) -> u32 {
    let step = V::splat(const { 31u32.wrapping_pow(N as u32) });
    // Each vector accumulates WIDTH independent streams. With at most
    // eight vectors the whole running state fits in registers.
    let mut accum = [V::splat(0); 8];
    for block in data {
        for (i, acc) in accum.iter_mut().take(N / V::WIDTH).enumerate() {
            let units = V::load(block.as_ptr().add(i * V::WIDTH));
            *acc = units.add_product(*acc, step);
        }
    }

    let powers = const { weights::<N>() };
    let mut total = V::splat(0);
    for (i, acc) in accum.iter().take(N / V::WIDTH).enumerate() {
        let w = powers
            .as_ptr()
            .add(i * V::WIDTH)
            .cast::<V>()
            .read_unaligned();
        total = total.add_product(*acc, w);
    }
    total.sum()
}

#[inline(always)]
unsafe fn vector<V: Lanes, T: Copy + Into<u32>>(data: &[T]) -> u32 {
    let mut result = 0u32;
    let mut tail = data;
    // More lanes hide multiply latency on long inputs. The smaller
    // batches following a nonempty prefix each contain at most one block.
    if V::WIDTH == 8 && tail.len() >= 512 {
        let (prefix, rest) = tail.as_chunks::<64>();
        result = blocks::<V, _, 64>(prefix);
        tail = rest;
    }
    if tail.len() >= 256 || (V::WIDTH == 8 && tail.len() >= 32) {
        let (prefix, rest) = tail.as_chunks::<32>();
        result = result
            .wrapping_mul(31u32.wrapping_pow(32))
            .wrapping_add(blocks::<V, _, 32>(prefix));
        tail = rest;
    }
    if tail.len() >= 16 {
        let (prefix, rest) = tail.as_chunks::<16>();
        result = result
            .wrapping_mul(31u32.wrapping_pow(16))
            .wrapping_add(blocks::<V, _, 16>(prefix));
        tail = rest;
    }
    if let Some((block, rest)) = tail.split_first_chunk::<8>() {
        result = result
            .wrapping_mul(31u32.wrapping_pow(8))
            .wrapping_add(blocks::<V, _, 8>(core::slice::from_ref(block)));
        tail = rest;
    }
    if V::WIDTH == 4 {
        if let Some((block, rest)) = tail.split_first_chunk::<4>() {
            result = result
                .wrapping_mul(31u32.wrapping_pow(4))
                .wrapping_add(blocks::<V, _, 4>(core::slice::from_ref(block)));
            tail = rest;
        }
    }
    scalar(result, tail)
}

#[cfg(all(
    target_arch = "aarch64",
    target_feature = "neon",
    target_endian = "little"
))]
mod simd {
    use super::*;
    use core::arch::aarch64::*;

    unsafe impl Lanes for uint32x4_t {
        const WIDTH: usize = 4;

        #[inline(always)]
        unsafe fn splat(value: u32) -> Self {
            vdupq_n_u32(value)
        }

        #[inline(always)]
        unsafe fn load<T>(src: *const T) -> Self {
            if size_of::<T>() == 1 {
                let bytes = vcreate_u8(src.cast::<u32>().read_unaligned() as u64);
                vmovl_u16(vget_low_u16(vmovl_u8(bytes)))
            } else {
                vmovl_u16(vld1_u16(src.cast()))
            }
        }

        #[inline(always)]
        unsafe fn add_product(self, a: Self, b: Self) -> Self {
            vmlaq_u32(self, a, b)
        }

        #[inline(always)]
        unsafe fn sum(self) -> u32 {
            vaddvq_u32(self)
        }
    }

    // The final N units use the fixed powers 31^(N-1)..1. The first
    // N units use a sliding window of higher powers followed by zeroes.
    // Repeated units in the overlap make no contribution. N is 4 or 8
    // and N <= len < 2*N, so both full-width loads fit.
    #[inline(always)]
    unsafe fn short<T, const N: usize>(data: &[T]) -> u32 {
        const fn prefix<const N: usize>() -> [u32; 16] {
            let mut powers = [0; 16];
            let mut i = 0;
            while i < N {
                powers[i] = 31u32.wrapping_pow((2 * N - 1 - i) as u32);
                i += 1;
            }
            powers
        }
        let first = const { prefix::<N>() };
        let last = const { weights::<N>() };
        let offset = 2 * N - data.len();
        let mut acc = vdupq_n_u32(0);
        for i in 0..N / 4 {
            let head = uint32x4_t::load(data.as_ptr().add(i * 4));
            let tail = uint32x4_t::load(data.as_ptr().add(data.len() - N + i * 4));
            acc = vmlaq_u32(acc, head, vld1q_u32(first.as_ptr().add(offset + i * 4)));
            acc = vmlaq_u32(acc, tail, vld1q_u32(last.as_ptr().add(i * 4)));
        }
        vaddvq_u32(acc)
    }

    #[inline(always)]
    pub(super) unsafe fn hash<T: Copy + Into<u32>>(data: &[T]) -> u32 {
        // Keep the existing vector loop for complete blocks. The tail has
        // 0..15 units. Compute its hash in parallel and combine it with
        // the prefix using h(prefix) * 31^n + h(tail).
        let n = data.len() & 15;
        let split = data.len() - n;
        let (prefix, tail) = data.split_at_unchecked(split);
        let initial = if split == 0 {
            0
        } else {
            vector::<uint32x4_t, _>(prefix)
        };
        let suffix = if n >= 8 {
            short::<T, 8>(tail)
        } else if n >= 4 {
            short::<T, 4>(tail)
        } else {
            return scalar(initial, tail);
        };
        let multipliers = const { weights::<16>() };
        initial
            .wrapping_mul(multipliers[15 - n])
            .wrapping_add(suffix)
    }
}

#[cfg(target_arch = "x86_64")]
mod simd {
    use super::*;
    use core::arch::x86_64::*;
    use core::sync::atomic::{AtomicU8, Ordering::Relaxed};

    unsafe impl Lanes for __m128i {
        const WIDTH: usize = 4;

        #[inline(always)]
        unsafe fn splat(value: u32) -> Self {
            _mm_set1_epi32(value as i32)
        }

        #[inline(always)]
        unsafe fn load<T>(src: *const T) -> Self {
            if size_of::<T>() == 1 {
                _mm_cvtepu8_epi32(_mm_loadu_si32(src.cast()))
            } else {
                _mm_cvtepu16_epi32(_mm_loadl_epi64(src.cast()))
            }
        }

        #[inline(always)]
        unsafe fn add_product(self, a: Self, b: Self) -> Self {
            _mm_add_epi32(self, _mm_mullo_epi32(a, b))
        }

        #[inline(always)]
        unsafe fn sum(self) -> u32 {
            let pairs = _mm_add_epi32(self, _mm_srli_si128::<8>(self));
            _mm_cvtsi128_si32(_mm_add_epi32(pairs, _mm_srli_si128::<4>(pairs))) as u32
        }
    }

    unsafe impl Lanes for __m256i {
        const WIDTH: usize = 8;

        #[inline(always)]
        unsafe fn splat(value: u32) -> Self {
            _mm256_set1_epi32(value as i32)
        }

        #[inline(always)]
        unsafe fn load<T>(src: *const T) -> Self {
            if size_of::<T>() == 1 {
                _mm256_cvtepu8_epi32(_mm_loadl_epi64(src.cast()))
            } else {
                _mm256_cvtepu16_epi32(_mm_loadu_si128(src.cast()))
            }
        }

        #[inline(always)]
        unsafe fn add_product(self, a: Self, b: Self) -> Self {
            _mm256_add_epi32(self, _mm256_mullo_epi32(a, b))
        }

        #[inline(always)]
        unsafe fn sum(self) -> u32 {
            _mm_add_epi32(
                _mm256_castsi256_si128(self),
                _mm256_extracti128_si256::<1>(self),
            )
            .sum()
        }
    }

    const SCALAR: u8 = 1;
    const SSE41: u8 = 2;
    const AVX2: u8 = 3;
    static MODE: AtomicU8 = AtomicU8::new(0);

    // core has no is_x86_feature_detected!(). AVX also needs OS support
    // for saving XMM/YMM registers. Concurrent first calls may both probe.
    #[cold]
    unsafe extern "C" fn detect() -> u8 {
        const SSE41_BIT: u32 = 1 << 19;
        const AVX_AND_XSAVE: u32 = (1 << 28) | (1 << 27) | (1 << 26);
        const XMM_AND_YMM: u64 = (1 << 1) | (1 << 2);
        const AVX2_BIT: u32 = 1 << 5;
        let features = __cpuid(1).ecx;
        let mode = if features & SSE41_BIT == 0 {
            SCALAR
        } else if features & AVX_AND_XSAVE == AVX_AND_XSAVE
            && _xgetbv(0) & XMM_AND_YMM == XMM_AND_YMM
            && __cpuid(0).eax >= 7
            && __cpuid_count(7, 0).ebx & AVX2_BIT != 0
        {
            AVX2
        } else {
            SSE41
        };
        MODE.store(mode, Relaxed);
        mode
    }

    #[target_feature(enable = "sse4.1")]
    unsafe fn sse<T: Copy + Into<u32>>(data: &[T]) -> u32 {
        vector::<__m128i, _>(data)
    }

    #[target_feature(enable = "avx2")]
    unsafe fn avx<T: Copy + Into<u32>>(data: &[T]) -> u32 {
        vector::<__m256i, _>(data)
    }

    #[test]
    fn exercise_each_supported_width_even_when_dispatch_prefers_avx2() {
        let wide = core::array::from_fn::<_, 544, _>(|i| (i as u16).wrapping_mul(40503));
        let narrow = wide.map(|unit| unit as u8);
        for offset in 0..16 {
            for len in [16, 31, 32, 33, 63, 64, 255, 256, 257, 511, 512, 513] {
                let bytes = &narrow[offset..offset + len];
                let units = &wide[offset..offset + len];
                if std::is_x86_feature_detected!("sse4.1") {
                    assert_eq!(unsafe { sse(bytes) }, scalar(0, bytes));
                    assert_eq!(unsafe { sse(units) }, scalar(0, units));
                }
                if std::is_x86_feature_detected!("avx2") {
                    assert_eq!(unsafe { avx(bytes) }, scalar(0, bytes));
                    assert_eq!(unsafe { avx(units) }, scalar(0, units));
                }
            }
        }
    }

    #[inline]
    pub(super) unsafe fn hash<T: Copy + Into<u32>>(data: &[T]) -> u32 {
        if data.len() >= 16 {
            let mode = MODE.load(Relaxed);
            let mode = if mode == 0 { detect() } else { mode };
            if mode == AVX2 && data.len() >= 32 {
                return avx(data);
            }
            if mode >= SSE41 {
                return sse(data);
            }
        }
        scalar(0, data)
    }
}

#[cfg(not(any(
    target_arch = "x86_64",
    all(
        target_arch = "aarch64",
        target_feature = "neon",
        target_endian = "little"
    )
)))]
mod simd {
    pub(super) unsafe fn hash<T: Copy + Into<u32>>(data: &[T]) -> u32 {
        super::scalar(0, data)
    }
}

#[inline]
pub(super) unsafe fn compute(view: super::View) -> i32 {
    // Strings are immutable, and even with a packed header UTF-16 data is
    // u16-aligned. Exclude Latin-1 padding and never widen a partial block.
    let result = if view.latin {
        simd::hash(core::slice::from_raw_parts(view.bytes, view.len))
    } else {
        simd::hash(core::slice::from_raw_parts(
            view.bytes.cast::<u16>(),
            view.len,
        ))
    };
    result as i32
}

#[cfg(test)]
mod tests {
    use super::compute;
    use crate::strings::{
        chars, flags, hash, latin, wide, Kotlin_String_hashCode, HASH_IS_ZERO, LATIN1, ODD,
    };
    use crate::{ArrayHeader, KRef};
    use core::{ptr, sync::atomic::Ordering::Relaxed};
    use std::vec::Vec;

    #[test]
    fn both_encodings_match_scalar_hash_at_all_vector_boundaries() {
        let units: Vec<_> = (0..10032u32)
            .map(|i| i.wrapping_mul(0x9e37_79b9).rotate_left(13) as u16)
            .collect();
        let bytes: Vec<_> = units.iter().map(|&x| x as u8).collect();
        let expanded: Vec<_> = bytes.iter().copied().map(u16::from).collect();

        for offset in 0..16 {
            let mut narrow = 0i32;
            let mut full = 0i32;
            for len in 0..=10000 {
                let range = offset..offset + len;
                if len <= 640 || len >= 9968 {
                    unsafe {
                        assert_eq!(compute(latin(&bytes[range.clone()])), narrow);
                        assert_eq!(compute(wide(&expanded[range.clone()])), narrow);
                        assert_eq!(compute(wide(&units[range])), full);
                    }
                }
                narrow = narrow
                    .wrapping_mul(31)
                    .wrapping_add(bytes[offset + len] as i32);
                full = full
                    .wrapping_mul(31)
                    .wrapping_add(units[offset + len] as i32);
            }
        }
    }

    #[test]
    fn overlapping_tail_counts_each_code_unit_once() {
        for prefix in [0, 16, 32, 256] {
            for tail in 4..16 {
                let len = prefix + tail;
                let mut bytes = [0u8; 272];
                let mut units = [0u16; 272];
                let mut weight = 1i32;
                for i in (0..len).rev() {
                    bytes[i] = 0xff;
                    units[i] = 0xffff;
                    unsafe {
                        assert_eq!(compute(latin(&bytes[..len])), weight.wrapping_mul(0xff));
                        assert_eq!(compute(wide(&units[..len])), weight.wrapping_mul(0xffff));
                    }
                    bytes[i] = 0;
                    units[i] = 0;
                    weight = weight.wrapping_mul(31);
                }
            }
        }
    }

    #[test]
    fn caches_negative_and_wrapped_zero_hashes_without_touching_encoding() {
        // The second seven-byte sequence represents 2^32 in base 31.
        for (input, expected) in [
            (*b"abcdefg", -1_206_291_356),
            ([4, 26, 0, 19, 29, 24, 4], 0),
        ] {
            let mut storage = [0u64; 4];
            let string: KRef = storage.as_mut_ptr().cast();
            unsafe {
                (*string.cast::<ArrayHeader>()).count = 5;
                flags(string).store(LATIN1 | ODD, Relaxed);
                ptr::copy_nonoverlapping(input.as_ptr(), chars(string), input.len());
                *chars(string).add(input.len()) = 0xff;
                assert_eq!(Kotlin_String_hashCode(string), expected);
                assert_eq!(hash(string).load(Relaxed), expected);
                let cached_zero = if expected == 0 { HASH_IS_ZERO } else { 0 };
                assert_eq!(flags(string).load(Relaxed), LATIN1 | ODD | cached_zero);
                assert_eq!(Kotlin_String_hashCode(string), expected);
            }
        }
    }
}
