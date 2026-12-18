/*
 * Copyright 2010-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "CallsChecker.hpp"

using namespace kotlin;

extern "C" ALWAYS_INLINE size_t* Kotlin_callsChecker_ignoreDepth() noexcept {
    return nullptr;
}

CallsCheckerIgnoreGuard::CallsCheckerIgnoreGuard() noexcept = default;
CallsCheckerIgnoreGuard::~CallsCheckerIgnoreGuard() = default;

CallsChecker::CallsChecker() noexcept = default;
CallsChecker::~CallsChecker() = default;
