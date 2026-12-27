/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/Unwind.hpp"

#include <algorithm>
#include <execinfo.h>
#include <thread>

#include "Runtime.h"

std::vector<void*> kotlin::porting::CaptureStackTrace(size_t skipFrames) noexcept {
    // Unwinding can take a lock of the dynamic loader. Like in Threading.cpp, wait for a thread that needs the runtime.
    std::thread([] { Kotlin_initRuntimeIfNeeded(); }).join();
    std::vector<void*> frames(128);
    frames.resize(CaptureStackTraceInto(skipFrames + 1, frames.data(), frames.size()));
    return frames;
}

size_t kotlin::porting::CaptureStackTraceInto(size_t skipFrames, void** frames, size_t capacity) noexcept {
    void* all[256];
    size_t size = backtrace(all, 256);
    // Omit this function as well.
    size_t skipped = std::min(size, skipFrames + 1);
    size_t count = std::min(size - skipped, capacity);
    std::copy_n(all + skipped, count, frames);
    return count;
}
