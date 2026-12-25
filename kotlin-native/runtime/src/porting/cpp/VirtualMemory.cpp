/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/VirtualMemory.hpp"

#include <cerrno>

#if KONAN_WINDOWS
#include "KAssert.h"
#else
#include <sys/mman.h>
#if KONAN_APPLE
#include <mach/vm_statistics.h>
#include "CompilerConstants.hpp"
#endif
#endif

void* kotlin::porting::MapAnonymousMemory(size_t size) noexcept {
#if KONAN_WINDOWS
    RuntimeFail("mmap is not available on mingw");
#else
    int flags = MAP_ANONYMOUS | MAP_PRIVATE;
    int fd = -1;
#if KONAN_APPLE
    auto tag = compiler::mmapTag();
    if (tag) fd = VM_MAKE_TAG(tag);
#else
#ifdef MAP_NORESERVE
    flags |= MAP_NORESERVE;
#endif
#if KONAN_LINUX && defined(MAP_POPULATE)
    flags |= MAP_POPULATE;
#endif
#endif
    void* memory = ::mmap(nullptr, size, PROT_READ | PROT_WRITE, flags, fd, 0);
    return memory == MAP_FAILED ? nullptr : memory;
#endif
}

int kotlin::porting::UnmapAnonymousMemory(void* address, size_t size) noexcept {
#if KONAN_WINDOWS
    RuntimeFail("mmap is not available on mingw");
#else
    return ::munmap(address, size) == 0 ? 0 : errno;
#endif
}
