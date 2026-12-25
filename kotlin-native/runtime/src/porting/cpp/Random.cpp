/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/Random.hpp"

#if KONAN_APPLE || KONAN_ANDROID
#include <stdlib.h>
#elif KONAN_LINUX
#include <cerrno>
#include <sys/syscall.h>
#include <unistd.h>
#elif KONAN_WINDOWS
#include <windows.h>
#include <bcrypt.h>
#include <ntdef.h>
#endif

int32_t kotlin::porting::FillRandomBytes(uint8_t* bytes, size_t size) noexcept {
#if KONAN_APPLE || KONAN_ANDROID
    arc4random_buf(bytes, size);
#elif KONAN_LINUX
    size_t count = 0;
    while (count < size) {
        long result = syscall(SYS_getrandom, bytes + count, size - count, 0);
        if (result > 0) {
            count += result;
        } else if (result == 0) {
            return EIO;
        } else if (errno != EINTR) {
            return errno;
        }
    }
#elif KONAN_WINDOWS
    if (size > ULONG_MAX) return ERROR_INVALID_PARAMETER;
    NTSTATUS status = BCryptGenRandom(nullptr, bytes, static_cast<ULONG>(size), BCRYPT_USE_SYSTEM_PREFERRED_RNG);
    if (!NT_SUCCESS(status)) return status;
#else
#error "Provide FillRandomBytes for this target"
#endif
    return 0;
}
