/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstddef>

namespace kotlin::porting {

// The image name must remain valid while the runtime formats this stack frame.
// Return nullptr if the loader cannot identify the image.
const char* ImageName(const void* address) noexcept;

// On success write a NUL-terminated name and the byte offset into the symbol.
// Leave the supplied fallback unchanged and return false for unknown addresses.
bool LookupSymbol(const void* address, char* buffer, size_t capacity, ptrdiff_t& offset) noexcept;

} // namespace kotlin::porting
