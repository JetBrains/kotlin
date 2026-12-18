/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Numeric intrinsics. Kotlin's saturating casts, bit operations and basic
//! arithmetic map directly to Rust core operations. Transcendentals use the
//! platform math library, as they do in the C++ runtime.

macro_rules! unaries {
    ($real:ty, $suffix:literal, $( $name:ident => $lib:ident ),+ $(,)?) => {
        $(
            #[export_name = concat!("Kotlin_math_", stringify!($name), $suffix)]
            pub extern "C" fn $name(x: $real) -> $real {
                extern "C" {
                    #[link_name = concat!(stringify!($lib), $suffix)]
                    fn call(x: $real) -> $real;
                }
                unsafe { call(x) }
            }
        )+
    };
}

// AArch64 has native scalar instructions for all four operations. Use
// core::arch so LLVM can inline these even in a freestanding runtime.
#[cfg(target_arch = "aarch64")]
mod hardware {
    use core::arch::aarch64::*;

    macro_rules! unary {
        ($name:ident, $wide:ident, $narrow:ident) => {
            pub mod $name {
                use super::*;
                #[inline(always)]
                pub fn double(x: f64) -> f64 {
                    unsafe { vget_lane_f64::<0>($wide(vdup_n_f64(x))) }
                }
                #[inline(always)]
                pub fn float(x: f32) -> f32 {
                    unsafe { vget_lane_f32::<0>($narrow(vdup_n_f32(x))) }
                }
            }
        };
    }

    unary!(round, vrndn_f64, vrndn_f32);
    unary!(ceil, vrndp_f64, vrndp_f32);
    unary!(floor, vrndm_f64, vrndm_f32);
    unary!(sqrt, vsqrt_f64, vsqrt_f32);
}

#[cfg(target_arch = "x86_64")]
mod hardware {
    use core::arch::x86_64::*;

    pub mod sqrt {
        use super::*;

        #[inline(always)]
        pub fn double(x: f64) -> f64 {
            unsafe { _mm_cvtsd_f64(_mm_sqrt_sd(_mm_setzero_pd(), _mm_set_sd(x))) }
        }

        #[inline(always)]
        pub fn float(x: f32) -> f32 {
            unsafe { _mm_cvtss_f32(_mm_sqrt_ss(_mm_set_ss(x))) }
        }
    }

    pub mod round {
        use super::*;
        use core::sync::atomic::{AtomicU8, Ordering::Relaxed};

        // roundeven[f] is absent on older Linux systems. Cache CPU support
        // locally so the general x86-64 binary can still use roundsd/roundss.
        #[inline]
        fn has_sse41() -> bool {
            if cfg!(target_feature = "sse4.1") {
                return true;
            }
            static SSE41: AtomicU8 = AtomicU8::new(0);
            let mut state = SSE41.load(Relaxed);
            if state == 0 {
                state = if unsafe { __cpuid(1) }.ecx & (1 << 19) != 0 {
                    2
                } else {
                    1
                };
                SSE41.store(state, Relaxed);
            }
            state == 2
        }

        #[target_feature(enable = "sse4.1")]
        unsafe fn round_double(x: f64) -> f64 {
            _mm_cvtsd_f64(_mm_round_sd::<_MM_FROUND_TO_NEAREST_INT>(
                _mm_setzero_pd(),
                _mm_set_sd(x),
            ))
        }

        #[target_feature(enable = "sse4.1")]
        unsafe fn round_float(x: f32) -> f32 {
            _mm_cvtss_f32(_mm_round_ss::<_MM_FROUND_TO_NEAREST_INT>(
                _mm_setzero_ps(),
                _mm_set_ss(x),
            ))
        }

        #[inline]
        pub fn double(x: f64) -> f64 {
            if has_sse41() {
                unsafe { round_double(x) }
            } else {
                super::super::round_fallback(x)
            }
        }

        #[inline]
        pub fn float(x: f32) -> f32 {
            if has_sse41() {
                unsafe { round_float(x) }
            } else {
                super::super::round_fallback(x as f64) as f32
            }
        }
    }
}

#[cfg(any(test, target_arch = "x86_64"))]
fn round_fallback(x: f64) -> f64 {
    // All finite values from 2^52 on are already integral. Addition quiets
    // signaling NaNs without losing their payload.
    if x.is_nan() {
        return x + x;
    }
    if x.abs() >= (1u64 << 52) as f64 {
        return x;
    }
    let integer = x as i64;
    let fraction = (x - integer as f64).abs();
    if fraction > 0.5 || (fraction == 0.5 && integer & 1 != 0) {
        integer as f64 + 1.0f64.copysign(x)
    } else {
        (integer as f64).copysign(x)
    }
}

macro_rules! floating_point {
    ($module:ident, $real:ty, $name:literal, $suffix:literal) => {
        pub mod $module {
            use super::hardware;

            unaries!($real, $suffix,
                sin => sin, cos => cos, tan => tan, asin => asin, acos => acos, atan => atan,
                sinh => sinh, cosh => cosh, tanh => tanh, asinh => asinh, acosh => acosh, atanh => atanh,
                exp => exp, expm1 => expm1, ln => log, log10 => log10, log2 => log2, ln1p => log1p, cbrt => cbrt,
            );

            #[cfg(target_arch = "x86_64")]
            unaries!($real, $suffix, ceil => ceil, floor => floor);

            #[cfg(target_arch = "aarch64")]
            #[export_name = concat!("Kotlin_math_ceil", $suffix)]
            pub extern "C" fn ceil(x: $real) -> $real { hardware::ceil::$module(x) }

            #[cfg(target_arch = "aarch64")]
            #[export_name = concat!("Kotlin_math_floor", $suffix)]
            pub extern "C" fn floor(x: $real) -> $real { hardware::floor::$module(x) }

            #[export_name = concat!("Kotlin_math_sqrt", $suffix)]
            pub extern "C" fn sqrt(x: $real) -> $real { hardware::sqrt::$module(x) }

            #[export_name = concat!("Kotlin_math_round", $suffix)]
            pub extern "C" fn round(x: $real) -> $real { hardware::round::$module(x) }

            #[export_name = concat!("Kotlin_math_abs", $suffix)]
            pub extern "C" fn abs(x: $real) -> $real { x.abs() }

            extern "C" {
                #[link_name = concat!("atan2", $suffix)]
                fn lib_atan2(y: $real, x: $real) -> $real;
                #[link_name = concat!("hypot", $suffix)]
                fn lib_hypot(x: $real, y: $real) -> $real;
                #[link_name = concat!("pow", $suffix)]
                fn lib_pow(x: $real, y: $real) -> $real;
                #[link_name = concat!("remainder", $suffix)]
                fn lib_remainder(x: $real, divisor: $real) -> $real;
            }

            #[export_name = concat!("Kotlin_math_atan2", $suffix)]
            pub extern "C" fn atan2(y: $real, x: $real) -> $real { unsafe { lib_atan2(y, x) } }

            #[export_name = concat!("Kotlin_math_hypot", $suffix)]
            pub extern "C" fn hypot(x: $real, y: $real) -> $real {
                if x.is_infinite() || y.is_infinite() { return <$real>::INFINITY; }
                if x.is_nan() || y.is_nan() { return <$real>::NAN; }
                unsafe { lib_hypot(x, y) }
            }

            #[export_name = concat!("Kotlin_math_", $name, "_pow")]
            pub extern "C" fn pow(base: $real, exponent: $real) -> $real {
                if exponent == 0.0 { return 1.0; }
                if exponent.is_nan() || (exponent.is_infinite() && base.abs() == 1.0) {
                    return <$real>::NAN;
                }
                unsafe { lib_pow(base, exponent) }
            }

            #[export_name = concat!("Kotlin_math_", $name, "_IEEErem")]
            pub extern "C" fn remainder(x: $real, divisor: $real) -> $real {
                unsafe { lib_remainder(x, divisor) }
            }

            #[export_name = concat!("Kotlin_math_", $name, "_withSign")]
            pub extern "C" fn with_sign(x: $real, sign: $real) -> $real { x.copysign(sign) }

            #[export_name = concat!("Kotlin_math_", $name, "_signBit")]
            pub extern "C" fn sign_bit(x: $real) -> bool { x.is_sign_negative() }

            #[export_name = concat!("Kotlin_math_", $name, "_nextUp")]
            pub extern "C" fn next_up(x: $real) -> $real {
                if x.is_nan() { x + x } else { x.next_up() }
            }

            #[export_name = concat!("Kotlin_math_", $name, "_nextDown")]
            pub extern "C" fn next_down(x: $real) -> $real {
                if x.is_nan() { x + x } else { x.next_down() }
            }

            #[export_name = concat!("Kotlin_math_", $name, "_nextTowards")]
            pub extern "C" fn next_towards(x: $real, to: $real) -> $real {
                if x == to { return to; } // Includes opposite signed zeros.
                if x < to { return x.next_up(); }
                if x > to { return x.next_down(); }
                x + to // NaN
            }

            #[export_name = concat!("Kotlin_", $name, "_isInfinite")]
            pub extern "C" fn is_infinite(x: $real) -> bool { x.is_infinite() }

            #[export_name = concat!("Kotlin_", $name, "_isNaN")]
            pub extern "C" fn is_nan(x: $real) -> bool { x.is_nan() }

            // Rust's float-to-integer casts saturate, truncate toward zero
            // and map NaN to zero. LLVM lowers these to fptosi.sat.
            #[export_name = concat!("Kotlin_", $name, "_toInt")]
            pub extern "C" fn to_int(x: $real) -> i32 { x as i32 }

            #[export_name = concat!("Kotlin_", $name, "_toLong")]
            pub extern "C" fn to_long(x: $real) -> i64 { x as i64 }
        }
    };
}

floating_point!(float, f32, "Float", "f");
floating_point!(double, f64, "Double", "");

// Narrowing happens *after* saturating to Int.
#[no_mangle]
pub extern "C" fn Kotlin_Float_toByte(x: f32) -> i8 {
    x as i32 as i8
}

#[no_mangle]
pub extern "C" fn Kotlin_Float_toShort(x: f32) -> i16 {
    x as i32 as i16
}

macro_rules! integer {
    ($module:ident, $ty:ty, $name:literal, $suffix:literal) => {
        pub mod $module {
            #[export_name = concat!("Kotlin_math_abs", $suffix)]
            pub extern "C" fn abs(x: $ty) -> $ty {
                x.wrapping_abs()
            }

            #[export_name = concat!("Kotlin_", $name, "_countOneBits")]
            pub extern "C" fn count_ones(x: $ty) -> i32 {
                x.count_ones() as i32
            }

            #[export_name = concat!("Kotlin_", $name, "_countTrailingZeroBits")]
            pub extern "C" fn trailing(x: $ty) -> i32 {
                x.trailing_zeros() as i32
            }

            #[export_name = concat!("Kotlin_", $name, "_countLeadingZeroBits")]
            pub extern "C" fn leading(x: $ty) -> i32 {
                x.leading_zeros() as i32
            }
        }
    };
}

integer!(int, i32, "Int", "i");
integer!(long, i64, "Long", "l");

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn casts_saturate_before_narrowing() {
        assert_eq!(double::to_int(f64::NAN), 0);
        assert_eq!(double::to_long(f64::NEG_INFINITY), i64::MIN);
        assert_eq!(float::to_int(f32::INFINITY), i32::MAX);
        assert_eq!(float::to_long(3.9), 3);
        assert_eq!(double::to_int(-0.9), 0);
        assert_eq!(Kotlin_Float_toByte(128.0), -128);
        assert_eq!(Kotlin_Float_toShort(f32::INFINITY), -1);
        assert_eq!(Kotlin_Float_toShort(f32::NEG_INFINITY), 0);
    }

    #[test]
    fn integer_min_and_zero_are_defined() {
        assert_eq!(int::abs(i32::MIN), i32::MIN);
        assert_eq!(long::abs(i64::MIN), i64::MIN);
        assert_eq!(int::leading(0), 32);
        assert_eq!(long::trailing(0), 64);
        assert_eq!(long::count_ones(-1), 64);
    }

    #[test]
    fn ties_round_to_even_preserving_negative_zero() {
        for x in [
            -2.5,
            -1.5,
            -0.5,
            -0.0,
            0.1,
            0.5,
            1.5,
            2.5,
            3.5,
            1e30,
            f64::INFINITY,
            f64::NEG_INFINITY,
        ] {
            let expected = x.round_ties_even();
            assert_eq!(double::round(x).to_bits(), expected.to_bits());
            assert_eq!(round_fallback(x).to_bits(), expected.to_bits());
            assert_eq!(
                float::round(x as f32).to_bits(),
                (expected as f32).to_bits()
            );
        }
        let signaling = f64::from_bits(0x7ff0_0000_0000_4321);
        assert_eq!(double::round(signaling).to_bits(), 0x7ff8_0000_0000_4321);
        assert_eq!(round_fallback(signaling).to_bits(), 0x7ff8_0000_0000_4321);
    }

    #[test]
    fn special_values_follow_kotlin_not_libm_shortcuts() {
        assert_eq!(float::hypot(f32::INFINITY, f32::NAN), f32::INFINITY);
        assert!(double::hypot(f64::NAN, 1.0).is_nan());
        assert_eq!(float::pow(f32::NAN, -0.0), 1.0);
        assert!(double::pow(-1.0, f64::INFINITY).is_nan());
        assert!(double::pow(1.0, f64::NAN).is_nan());
        assert_eq!(double::remainder(7.0, 2.0), -1.0);
        assert_eq!(
            double::next_towards(0.0, -0.0).to_bits(),
            (-0.0f64).to_bits()
        );
        assert_eq!(float::next_up(-0.0).to_bits(), 1);
        assert_eq!(double::next_down(0.0).to_bits(), 0x8000_0000_0000_0001);
        assert!(float::next_towards(1.0, f32::NAN).is_nan());
        assert!(double::sign_bit(double::with_sign(1.0, -0.0)));
    }
}
