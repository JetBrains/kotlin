/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstddef>

#include "porting/Calls.hpp"

namespace kotlin::porting {

// Map a private, zero-filled, writable region. Size may not be a multiple of the page size.
// Return nullptr and set errno on failure. Called by the allocator without a Kotlin thread.
KONAN_PORTING_SAFE_CALL void* MapAnonymousMemory(size_t size) noexcept;
// Release the whole region with the original requested size. Return zero or an errno value.
KONAN_PORTING_SAFE_CALL int UnmapAnonymousMemory(void* address, size_t size) noexcept;

} // namespace kotlin::porting
