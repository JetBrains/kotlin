/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/CpuFeatures.hpp"

#if defined(__arm__) && defined(__ARM_NEON)
#if defined(__ANDROID__)
#include <cpu-features.h>
#elif defined(__linux__)
#include <asm/hwcap.h>
#include <sys/auxv.h>
#endif
#endif

namespace {

kotlin::porting::CpuFeatures detectFeatures() noexcept {
    kotlin::porting::CpuFeatures features;
#if (defined(__x86_64__) || defined(__i386__)) && __has_builtin(__builtin_cpu_supports)
    features.sse41 = __builtin_cpu_supports("sse4.1");
    features.avx2 = __builtin_cpu_supports("avx2");
#elif defined(__aarch64__) && defined(__ARM_NEON)
    features.neon = true;
#elif defined(__arm__) && defined(__ARM_NEON)
#if defined(__ANDROID__)
    features.neon = android_getCpuFeatures() & ANDROID_CPU_ARM_FEATURE_NEON;
#elif defined(__APPLE__)
    features.neon = true;
#elif defined(__linux__)
    features.neon = getauxval(AT_HWCAP) & HWCAP_NEON;
#endif
#endif
    return features;
}

} // namespace

const kotlin::porting::CpuFeatures kotlin::porting::cpuFeatures = detectFeatures();
