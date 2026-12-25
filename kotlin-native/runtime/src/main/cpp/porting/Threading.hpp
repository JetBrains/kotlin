/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstdint>
#include <thread>

#include "porting/Calls.hpp"

namespace kotlin::porting {

// Worker.platformThreadId exposes the OS handle as a ULong. Both functions
// must return the same value for a given live thread. This is separate from
// the numeric ID used in runtime diagnostics (ThreadId.hpp).
KONAN_PORTING_SAFE_CALL uint64_t CurrentThreadHandle() noexcept;
uint64_t ThreadHandleOf(std::thread& thread) noexcept;

// Best effort. Return 0 on success or an errno value.
int SetThreadName(const char* name) noexcept;

} // namespace kotlin::porting
