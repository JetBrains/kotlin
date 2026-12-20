/*
 * Copyright 2010-2022 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "std_support/CStdlib.hpp"

#if KONAN_SWITCH || KONAN_N64
#include <cstdlib>
#include <malloc.h>
#else
#include <mm_malloc.h>
#endif

#include "Alignment.hpp"
#include "KAssert.h"

using namespace kotlin;

void* std_support::aligned_malloc(std::size_t alignment, std::size_t size) noexcept {
    // Enforcing alignment requirements of std::aligned_alloc.
    RuntimeAssert(IsValidAlignment(alignment), "Invalid alignment %zu", alignment);
    RuntimeAssert(IsAligned(size, alignment), "Size %zu must be aligned to %zu", size, alignment);
#if KONAN_SWITCH || KONAN_N64
    return ::memalign(alignment, size);
#else
    return ::_mm_malloc(size, alignment);
#endif
}

void std_support::aligned_free(void* ptr) noexcept {
#if KONAN_SWITCH || KONAN_N64
    std::free(ptr);
#else
    return ::_mm_free(ptr);
#endif
}
