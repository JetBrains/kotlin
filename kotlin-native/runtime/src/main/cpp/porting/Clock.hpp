/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstdint>

#include "porting/Calls.hpp"

namespace kotlin::porting {

// One steady time base for the scheduler, GC statistics, workers and TimeSource.Monotonic.
// Must not block or allocate. The epoch is arbitrary and shared by all threads.
KONAN_PORTING_SAFE_CALL int64_t MonotonicTimeNanos() noexcept;

// Nanoseconds since the Unix epoch. This clock may be adjusted by the OS.
KONAN_PORTING_SAFE_CALL int64_t SystemTimeNanos() noexcept;

} // namespace kotlin::porting
