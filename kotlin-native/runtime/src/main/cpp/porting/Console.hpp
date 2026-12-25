/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include <cstdint>

namespace kotlin::porting {

// The runtime writes UTF-8 bytes, including embedded NULs. Error output must also
// be available during initialization and while reporting a runtime failure.
void InitConsole() noexcept;
void WriteConsoleUtf8(const char* bytes, uint32_t size, bool error) noexcept;
void FlushConsole() noexcept;
// Return true for a logging sink that terminates each message itself.
bool ConsoleAddsNewline() noexcept;

// Legacy readLine reads a chunk. Return a byte count, zero at EOF or negative on failure.
int32_t ReadConsoleUtf8(void* bytes, uint32_t capacity) noexcept;
// readln reads one unsigned byte at a time. Return -1 at EOF and -2 on failure.
int ReadConsoleByte() noexcept;

} // namespace kotlin::porting
