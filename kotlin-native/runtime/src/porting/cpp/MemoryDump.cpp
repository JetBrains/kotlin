/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/MemoryDump.hpp"

#include <cerrno>

#if KONAN_WINDOWS
#include <io.h>
#else
#include <unistd.h>
#endif

std::FILE* kotlin::porting::OpenMemoryDumpStream(int fd) noexcept {
    if (fd < 0) {
        errno = EBADF;
        return nullptr;
    }
    // Never let fclose take ownership of the caller's descriptor.
#if KONAN_WINDOWS
    int copy = _dup(fd);
    if (copy == -1) return nullptr;
    auto* stream = _fdopen(copy, "wb");
#else
    int copy = dup(fd);
    if (copy == -1) return nullptr;
    auto* stream = fdopen(copy, "wb");
#endif
    if (!stream) {
        int error = errno;
#if KONAN_WINDOWS
        _close(copy);
#else
        close(copy);
#endif
        errno = error;
    }
    return stream;
}
