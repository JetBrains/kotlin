/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstdio>

namespace kotlin::porting {

// Open a binary stream for a heap dump. The caller retains fd and closes the
// returned stream independently. Both share the file offset. On error return
// nullptr and set errno. Called while all other Kotlin threads are suspended.
std::FILE* OpenMemoryDumpStream(int fd) noexcept;

} // namespace kotlin::porting
