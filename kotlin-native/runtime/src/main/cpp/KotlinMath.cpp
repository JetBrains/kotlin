/*
 * Copyright 2010-2018 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include <float.h>
#include <math.h>
#include <stdlib.h>

#include "DoubleConversions.h"
#include "Exceptions.h"
#include "Types.h"
#include "porting/CpuFeatures.hpp"

#if __has_builtin(__builtin_roundeven) && __has_builtin(__builtin_roundevenf) && \
    (defined(__aarch64__) || defined(__SSE4_1__))
// On aarch64 and on x86 with SSE 4.1, LLVM emits __builtin_roundeven[f] as instructions, on other targets it emits a
// call to the actual roundeven function, which is not present in the libc version(s) that Kotlin runtime currently
// depends on on Linux and Windows, leading to linking errors on those platforms, hence the fallback path.
//
// Once all supported targets can use __builtin_roundeven[f] without relying on unavailable libc symbols, the runtime
// SSE 4.1 dispatch and fallback paths can be removed.
#define KONAN_USE_BUILTIN_ROUNDEVEN 1
#else
#define KONAN_USE_BUILTIN_ROUNDEVEN 0
#endif
// Even if we can't use the builtins unconditionally, we are still able to:
// - compile SSE 4.1-targeted functions calling the builtins
// - ask the runtime port whether the CPU supports SSE 4.1 before calling them
#if !KONAN_USE_BUILTIN_ROUNDEVEN && defined(__x86_64__) && \
    __has_builtin(__builtin_roundeven) && \
    __has_builtin(__builtin_roundevenf) && \
    __has_attribute(target)
#define KONAN_USE_RUNTIME_SSE41_ROUNDEVEN 1
#else
#define KONAN_USE_RUNTIME_SSE41_ROUNDEVEN 0
#endif

#if (__MINGW32__ || __MINGW64__)
#define KONAN_NEED_ASINH_ACOSH 1
#else
#define KONAN_NEED_ASINH_ACOSH 0
#endif


#if KONAN_NEED_ASINH_ACOSH
namespace {

    // MinGW's implmenetation of asinh/acosh function returns NaN for large arguments so we use another implementation.
    // Both implementations derived from boost special math functions and are also used by Kotlin/JVM.
    // Copyright Eric Ford & Hubert Holin 2001.

    constexpr KDouble LN2 = 0.69314718055994530942;
    constexpr KDouble SQRT2 = 1.41421356237309504880;

    KDouble taylor_2_bound = sqrt(DBL_EPSILON);
    KDouble taylor_n_bound = sqrt(taylor_2_bound);
    KDouble upper_taylor_2_bound = 1.0 / taylor_2_bound;
    KDouble upper_taylor_n_bound = 1.0 / taylor_n_bound;

    KDouble custom_asinh(KDouble x) {
        if (x >= +taylor_n_bound) {
            if (x > upper_taylor_n_bound) {
                if (x > upper_taylor_2_bound) {
                    // approximation by laurent series in 1/x at 0+ order from -1 to 0
                    return log(x) + LN2;
                } else {
                    // approximation by laurent series in 1/x at 0+ order from -1 to 1
                    return log(x * 2 + (1.0 / (x * 2)));
                }
            } else {
                return log(x + sqrt(x * x + 1));
            }
        } else if (x <= -taylor_n_bound) {
            return -custom_asinh(-x);
        } else {
            // approximation by taylor series in x at 0 up to order 2
            KDouble result = x;
            if (fabs(x) >= taylor_2_bound) {
                // approximation by taylor series in x at 0 up to order 4
                result -= (x * x * x) / 6;
            }
            return result;
        }
    }

    KDouble custom_acosh(KDouble x) {
        if (x < 1) {
            return NAN;
        } else if (x > upper_taylor_2_bound) {
            // approximation by laurent series in 1/x at 0+ order from -1 to 0
            return log(x) + LN2;
        } else if (x - 1 >= taylor_n_bound) {
            return log(x + sqrt(x * x - 1));
        } else {
            KDouble y = sqrt(x - 1);
            // approximation by taylor series in y at 0 up to order 2
            KDouble result = y;
            if (y >= taylor_2_bound) {
                // approximation by taylor series in y at 0 up to order 4
                result -= (y * y * y) / 12;
            }
            return SQRT2 * result;
        }
    }
}
#endif

#if KONAN_USE_RUNTIME_SSE41_ROUNDEVEN
namespace {
    __attribute__((target("sse4.1")))
    KDouble roundevenSse41(KDouble x) {
        return __builtin_roundeven(x);
    }

    __attribute__((target("sse4.1")))
    KFloat roundevenfSse41(KFloat x) {
        return __builtin_roundevenf(x);
    }
}
#endif

namespace {
    // On some architectures (e.g. RISC-V), ceil and floor leave signaling NaNs untouched
    // and arithmetic canonicalizes NaNs. Set the quiet bit without changing the sign or payload.
#if KONAN_X64 || KONAN_X86 || KONAN_ARM64 || KONAN_ARM32
    constexpr bool needsExplicitNaNQuieting = false;
#else
    constexpr bool needsExplicitNaNQuieting = true;
#endif

    inline KDouble quietNaN(KDouble x) {
        return bitsToDouble(doubleToBits(x) | (KLong{1} << (DBL_MANT_DIG - 2)));
    }

    inline KFloat quietNaN(KFloat x) {
        return bitsToFloat(floatToBits(x) | (KInt{1} << (FLT_MANT_DIG - 2)));
    }
}

extern "C" {

// region Double math.

KDouble Kotlin_math_sin(KDouble x) { return sin(x); }
KDouble Kotlin_math_cos(KDouble x) { return cos(x); }
KDouble Kotlin_math_tan(KDouble x) { return tan(x); }
KDouble Kotlin_math_asin(KDouble x) { return asin(x); }
KDouble Kotlin_math_acos(KDouble x) { return acos(x); }
KDouble Kotlin_math_atan(KDouble x) { return atan(x); }
KDouble Kotlin_math_atan2(KDouble y, KDouble x) { return atan2(y, x); }

KDouble Kotlin_math_sinh(KDouble x) { return sinh(x); }
KDouble Kotlin_math_cosh(KDouble x) { return cosh(x); }
KDouble Kotlin_math_tanh(KDouble x) { return tanh(x); }

KDouble Kotlin_math_asinh(KDouble x) {
#if (KONAN_NEED_ASINH_ACOSH)
    return custom_asinh(x);
#else
    return asinh(x);
#endif
}

KDouble Kotlin_math_acosh(KDouble x) {
#if (KONAN_NEED_ASINH_ACOSH)
    return custom_acosh(x);
#else
    return acosh(x);
#endif
}

KDouble Kotlin_math_atanh(KDouble x) { return atanh(x); }

KDouble Kotlin_math_hypot(KDouble x, KDouble y) {
  if (__builtin_isinf(x) || __builtin_isinf(y)) return INFINITY;
  if (__builtin_isnan(x) || __builtin_isnan(y)) return NAN;
  return hypot(x, y);
}

KDouble Kotlin_math_sqrt(KDouble x) { return sqrt(x); }
KDouble Kotlin_math_exp(KDouble x) { return exp(x); }
KDouble Kotlin_math_expm1(KDouble x) { return expm1(x); }

KDouble Kotlin_math_ln(KDouble x) { return log(x); }
KDouble Kotlin_math_log10(KDouble x) { return log10(x); }
KDouble Kotlin_math_log2(KDouble x) { return log2(x); }
KDouble Kotlin_math_ln1p(KDouble x) { return log1p(x); }

KDouble Kotlin_math_ceil(KDouble x) {
    if (needsExplicitNaNQuieting && __builtin_isnan(x)) return quietNaN(x);
    return ceil(x);
}
KDouble Kotlin_math_floor(KDouble x) {
    if (needsExplicitNaNQuieting && __builtin_isnan(x)) return quietNaN(x);
    return floor(x);
}
KDouble Kotlin_math_round(KDouble x) {
#if KONAN_USE_BUILTIN_ROUNDEVEN
    return __builtin_roundeven(x);
#elif KONAN_USE_RUNTIME_SSE41_ROUNDEVEN
    if (kotlin::porting::cpuFeatures.sse41) {
        return roundevenSse41(x);
    }
#endif
    // If |x| >= 2^52, x is already integral or infinity. The condition is inverted to also be true on NaN.
    // The check also guarantees that the cast of x to int64_t below is defined.
    if (!(fabs(x) < 0x1p52)) {
        if (__builtin_isnan(x)) {
            if (needsExplicitNaNQuieting) return quietNaN(x);
            // Arithmetic quiets signaling NaNs, preserving the rest of their payload, just like roundeven.
            return x + x;
        }
        return x;
    }

    KDouble rounded = __builtin_trunc(x);
    // The subtraction is exact according to https://en.wikipedia.org/wiki/Sterbenz_lemma.
    KDouble fraction = fabs(x - rounded);
    const bool isOdd = static_cast<int64_t>(rounded) % 2 != 0;

    if (fraction > 0.5 || (fraction == 0.5 && isOdd)) {
        // Also exact because of the initial range check: all integers are exactly representable.
        rounded += copysign(1.0, x);
    }

    return copysign(rounded, x);
}

KDouble Kotlin_math_abs(KDouble x) { return fabs(x); }

KDouble Kotlin_math_cbrt(KDouble x) { return cbrt(x); }

// extensions

KDouble Kotlin_math_Double_pow(KDouble thiz, KDouble x) {
  // Kotlin corner cases
  if (x == 0.0 || x == -0.0) return 1.0;
  if (__builtin_isnan(x)) return NAN;
  if (__builtin_isinf(x) && (thiz == 1.0 || thiz == -1.0)) return NAN;
  return pow(thiz, x);
}

KDouble Kotlin_math_Double_IEEErem(KDouble thiz, KDouble divisor) { return remainder(thiz, divisor); }
KDouble Kotlin_math_Double_withSign(KDouble thiz, KDouble sign) { return copysign(thiz, sign); }

KDouble Kotlin_math_Double_nextUp(KDouble thiz) { return nextafter(thiz, HUGE_VAL); }
KDouble Kotlin_math_Double_nextDown(KDouble thiz) { return nextafter(thiz, -HUGE_VAL); }
KDouble Kotlin_math_Double_nextTowards(KDouble thiz, KDouble to) {
    return (thiz == to) ? to : nextafter(thiz, to);
}

KBoolean Kotlin_math_Double_signBit(KDouble thiz) { return signbit(thiz) != 0; }

// endregion

// region Float math.

KFloat Kotlin_math_sinf(KFloat x) { return sinf(x); }
KFloat Kotlin_math_cosf(KFloat x) { return cosf(x); }
KFloat Kotlin_math_tanf(KFloat x) { return tanf(x); }
KFloat Kotlin_math_asinf(KFloat x) { return asinf(x); }
KFloat Kotlin_math_acosf(KFloat x) { return acosf(x); }
KFloat Kotlin_math_atanf(KFloat x) { return atanf(x); }
KFloat Kotlin_math_atan2f(KFloat y, KFloat x) { return atan2f(y, x); }

KFloat Kotlin_math_sinhf(KFloat x) { return sinhf(x); }
KFloat Kotlin_math_coshf(KFloat x) { return coshf(x); }
KFloat Kotlin_math_tanhf(KFloat x) { return tanhf(x); }

KFloat Kotlin_math_asinhf(KFloat x) {
#if (KONAN_NEED_ASINH_ACOSH)
    return (KFloat)custom_asinh((KDouble)x);
#else
    return asinhf(x);
#endif
}

KFloat Kotlin_math_acoshf(KFloat x) {
#if (KONAN_NEED_ASINH_ACOSH)
    return (KFloat)custom_acosh((KDouble)x);
#else
    return acoshf(x);
#endif
}

KFloat Kotlin_math_atanhf(KFloat x) { return atanhf(x); }

KFloat Kotlin_math_hypotf(KFloat x, KFloat y) {
  if (__builtin_isinf(x) || __builtin_isinf(y)) return INFINITY;
  if (__builtin_isnan(x) || __builtin_isnan(y)) return NAN;
  return hypotf(x, y);
}

KFloat Kotlin_math_sqrtf(KFloat x) { return sqrtf(x); }
KFloat Kotlin_math_expf(KFloat x) { return expf(x); }
KFloat Kotlin_math_expm1f(KFloat x) { return expm1f(x); }

KFloat Kotlin_math_lnf(KFloat x) { return logf(x); }
KFloat Kotlin_math_log10f(KFloat x) { return log10f(x); }
KFloat Kotlin_math_log2f(KFloat x) { return log2f(x); }
KFloat Kotlin_math_ln1pf(KFloat x) { return log1pf(x); }

KFloat Kotlin_math_ceilf(KFloat x) {
    if (needsExplicitNaNQuieting && __builtin_isnan(x)) return quietNaN(x);
    return ceilf(x);
}
KFloat Kotlin_math_floorf(KFloat x) {
    if (needsExplicitNaNQuieting && __builtin_isnan(x)) return quietNaN(x);
    return floorf(x);
}
KFloat Kotlin_math_roundf(KFloat x) {
#if KONAN_USE_BUILTIN_ROUNDEVEN
    return __builtin_roundevenf(x);
#elif KONAN_USE_RUNTIME_SSE41_ROUNDEVEN
    if (kotlin::porting::cpuFeatures.sse41) {
        return roundevenfSse41(x);
    }
#endif
    // If |x| >= 2^23, x is already integral or infinity. The condition is inverted to also be true on NaN.
    // The check also guarantees that the cast of x to int32_t below is defined.
    if (!(fabsf(x) < 0x1p23f)) {
        if (__builtin_isnan(x)) {
            if (needsExplicitNaNQuieting) return quietNaN(x);
            // Arithmetic quiets signaling NaNs, preserving the rest of their payload, just like roundevenf.
            return x + x;
        }
        return x;
    }

    KFloat rounded = __builtin_truncf(x);
    // The subtraction is exact according to https://en.wikipedia.org/wiki/Sterbenz_lemma.
    KFloat fraction = fabsf(x - rounded);
    const bool isOdd = static_cast<int32_t>(rounded) % 2 != 0;

    if (fraction > 0.5f || (fraction == 0.5f && isOdd)) {
        // Also exact because of the initial range check: all integers are exactly representable.
        rounded += copysignf(1.0f, x);
    }

    return copysignf(rounded, x);
}

KFloat Kotlin_math_absf(KFloat x) { return fabsf(x); }

KFloat Kotlin_math_cbrtf(KFloat x) { return cbrtf(x); }

// extensions

KFloat Kotlin_math_Float_pow(KFloat thiz, KFloat x) {
  // Kotlin corner cases
  if (x == 0.0 || x == -0.0) return 1.0;
  if (__builtin_isnan(x)) return NAN;
  if (__builtin_isinf(x) && (thiz == 1.0 || thiz == -1.0)) return NAN;
  return powf(thiz, x);
}

KFloat Kotlin_math_Float_IEEErem(KFloat thiz, KFloat divisor) { return remainderf(thiz, divisor); }
KFloat Kotlin_math_Float_withSign(KFloat thiz, KFloat sign) { return copysignf(thiz, sign); }

KFloat Kotlin_math_Float_nextUp(KFloat thiz) { return nextafterf(thiz, HUGE_VALF); }
KFloat Kotlin_math_Float_nextDown(KFloat thiz) { return nextafterf(thiz, -HUGE_VALF); }
KFloat Kotlin_math_Float_nextTowards(KFloat thiz, KFloat to) {
    return (thiz == to) ? to : nextafterf(thiz, to);
}

KBoolean Kotlin_math_Float_signBit(KFloat thiz) { return signbit(thiz) != 0; }

// endregion

// region Integer math.

KInt Kotlin_math_absi(KInt x) { return __builtin_elementwise_abs(x); }
KLong Kotlin_math_absl(KLong x) { return __builtin_elementwise_abs(x); }

// endregion

} // extern "C"
