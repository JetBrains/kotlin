/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */


#pragma once

#include "CallsChecker.hpp"

// These low-level operations must be safe while Kotlin is runnable, including
// during initialization. Keep each boundary intact until the external calls
// checker runs, otherwise it can attribute an inlined OS call to the caller.
// The exemption applies to this function only. Helpers have their own checks.
#define KONAN_PORTING_SAFE_CALL NO_INLINE NO_EXTERNAL_CALLS_CHECK
