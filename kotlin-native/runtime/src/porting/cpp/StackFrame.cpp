/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/StackFrame.hpp"

#include <cstdint>

void* kotlin::porting::SourceInfoAddress(void* returnAddress) noexcept {
#if (defined(KONAN_ARM32) || defined(KONAN_ARM64)) && !defined(KONAN_WINDOWS)
    // Clear the instruction set bit before stepping back into the previous instruction.
    return reinterpret_cast<void*>((reinterpret_cast<uintptr_t>(returnAddress) & ~uintptr_t{1}) - 1);
#elif !defined(KONAN_WINDOWS)
    return reinterpret_cast<void*>(reinterpret_cast<uintptr_t>(returnAddress) - 1);
#else
    return returnAddress;
#endif
}
