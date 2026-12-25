/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstddef>
#include <cstdint>

namespace kotlin::porting {

// Fill the entire buffer using the OS random source for UUIDs. Return zero on
// success or a platform error code if the buffer cannot be filled. May block.
int32_t FillRandomBytes(uint8_t* bytes, size_t size) noexcept;

} // namespace kotlin::porting
