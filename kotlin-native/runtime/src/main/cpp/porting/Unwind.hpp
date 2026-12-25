/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstddef>
#include <vector>

#include "Common.h"

namespace kotlin::porting {

// Capture return addresses from the caller outwards, discarding skipFrames callers.
// Keep the port entry points out of line so the number of skipped frames is stable.
NO_INLINE std::vector<void*> CaptureStackTrace(size_t skipFrames) noexcept;

// For error paths with a fixed buffer. Write at most capacity addresses, without
// allocating, and return the number written. Zero capacity is valid.
NO_INLINE size_t CaptureStackTraceInto(size_t skipFrames, void** frames, size_t capacity) noexcept;

} // namespace kotlin::porting
