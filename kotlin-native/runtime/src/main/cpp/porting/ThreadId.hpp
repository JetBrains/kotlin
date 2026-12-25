/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstdint>

#include "porting/Calls.hpp"

namespace kotlin::porting {

// A numeric ID unique among live threads. Called during startup, GC and error reporting.
// Do not use the Kotlin runtime, acquire locks or allocate here.
KONAN_PORTING_SAFE_CALL uintptr_t CurrentThreadId() noexcept;

} // namespace kotlin::porting
