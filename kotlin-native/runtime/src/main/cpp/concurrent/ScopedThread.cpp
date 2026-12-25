/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "ScopedThread.hpp"

#include <cstring>

#include "Logging.hpp"
#include "porting/Threading.hpp"

void kotlin::internal::setCurrentThreadName(std::string_view name) noexcept {
    int error = porting::SetThreadName(name.data());
    if (error != 0) {
        RuntimeLogWarning({logging::Tag::kRT}, "Failed to set thread name: %s", std::strerror(error));
    }
}
