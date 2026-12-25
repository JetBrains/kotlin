/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

#include "porting/Calls.hpp"

namespace kotlin::porting {

using ThreadExitCallback = void (*)(void*);

// The runtime registers callbacks in native state. Run them on their
// registering thread in reverse order when it exits. Callbacks registered
// during teardown run after the current batch, with the key still cleared.
void OnThreadExit(ThreadExitCallback callback, void* argument) noexcept;

// Called in native state just before a runtime-owned Kotlin thread returns.
// If the OS runs exit callbacks under a lock, drain them here and clear the key
// before invoking them. Foreign threads must still use the OS callback.
void OnRuntimeThreadFinishing() noexcept;

// False until the process-wide key has been initialized. Then true on a
// thread without a handler, including when its callbacks are running.
// Do not skip the initial thread's eager initializers before the first registration.
// Never touch C++ thread_local objects here. The external calls checker uses this
// before it can safely access its own thread-local guard.
KONAN_PORTING_SAFE_CALL bool IsThreadExitKeyCleared() noexcept;

} // namespace kotlin::porting
