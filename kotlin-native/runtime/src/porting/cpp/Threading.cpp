/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/Threading.hpp"

#include <cstring>
#include <pthread.h>

namespace {

uint64_t asNumber(pthread_t handle) noexcept {
    static_assert(sizeof(handle) <= sizeof(uint64_t), "Casting pthread_t to ULong will lose data");
    uint64_t result = 0;
    std::memcpy(&result, &handle, sizeof(handle));
    return result;
}

} // namespace

uint64_t kotlin::porting::CurrentThreadHandle() noexcept {
    return asNumber(pthread_self());
}

uint64_t kotlin::porting::ThreadHandleOf(std::thread& thread) noexcept {
    return asNumber(thread.native_handle());
}

int kotlin::porting::SetThreadName(const char* name) noexcept {
#if KONAN_APPLE
    return pthread_setname_np(name);
#else
    return pthread_setname_np(pthread_self(), name);
#endif
}
