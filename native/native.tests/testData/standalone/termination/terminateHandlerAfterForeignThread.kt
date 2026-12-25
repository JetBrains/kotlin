// TARGET_BACKEND: NATIVE
// EXIT_CODE: 37

// MODULE: cinterop
// FILE: terminateHandler.def
language = C
---
void installHandler(void);
void runInNewThread(void(*callback)(void));
void terminateProcess(void);

// FILE: terminateHandler.cpp
#include <cstdlib>
#include <exception>
#include <thread>

extern "C" void installHandler(void) {
    std::set_terminate([] { std::_Exit(37); });
}

extern "C" void runInNewThread(void(*callback)(void)) {
    std::thread(callback).join();
}

extern "C" void terminateProcess(void) {
    std::terminate();
}

// MODULE: main(cinterop)
// FILE: main.kt
@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

import kotlinx.cinterop.staticCFunction
import terminateHandler.*

fun main() {
    installHandler()
    // Reinstall the Kotlin handler on top of the native one.
    setUnhandledExceptionHook(null)
    // The runtime installs its handler on this thread too. The C++ library may keep a separate handler for each thread,
    // so the handler replaced there must not be mixed up with the one replaced on the main thread.
    runInNewThread(staticCFunction<Unit> {})
    terminateProcess()
}
