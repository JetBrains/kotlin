/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <chrono>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <mutex>

#include "CallsChecker.hpp"
#include "Exceptions.h"
#include "Memory.h"

using namespace kotlin;

extern "C" bool Kotlin_Rust_tryEnterContended(uint32_t* state) noexcept;
extern "C" bool Kotlin_Rust_releaseForWait(uint32_t* state) noexcept;

namespace {

// The state word is accessed atomically in monitor.rs. The mutex only protects
// parking and notification. Never switch to runnable while holding this mutex.
struct Monitor {
    uint32_t state = 0;
    std::mutex mutex;
    std::condition_variable entrants;
    std::condition_variable waiters;

    void acquire(std::unique_lock<std::mutex>& lock) {
        entrants.wait(lock, [this] { return Kotlin_Rust_tryEnterContended(&state); });
    }

    void release() noexcept {
        if (Kotlin_Rust_releaseForWait(&state)) entrants.notify_one();
    }
};

static_assert(offsetof(Monitor, state) == 0);

} // namespace

extern "C" void Kotlin_Rust_parkOnMonitor(Monitor* monitor) {
    wrappingCppExceptions([&] {
        ThreadStateGuard guard(ThreadState::kNative, false);
        std::unique_lock lock{monitor->mutex};
        monitor->acquire(lock);
    });
}

extern "C" void Kotlin_Rust_releaseContendedMonitor(Monitor* monitor) {
    wrappingCppExceptions([&] {
        CallsCheckerIgnoreGuard guard;
        std::lock_guard lock{monitor->mutex};
        monitor->release();
    });
}

extern "C" void Kotlin_Monitor_wait(Monitor* monitor, KLong timeoutMillis) {
    wrappingCppExceptions([&] {
        ThreadStateGuard guard(ThreadState::kNative, false);
        std::unique_lock lock{monitor->mutex};
        monitor->release();
        try {
            if (timeoutMillis == 0) {
                monitor->waiters.wait(lock);
            } else {
                monitor->waiters.wait_for(lock, std::chrono::milliseconds{timeoutMillis});
            }
        } catch (...) {
            monitor->acquire(lock);
            throw;
        }
        monitor->acquire(lock);
    });
}

// A new owner may have entered without taking mutex. Synchronize with the
// interval between releasing the monitor and parking on the condition.
extern "C" void Kotlin_Monitor_notify(Monitor* monitor) noexcept {
    CallsCheckerIgnoreGuard guard;
    std::lock_guard lock{monitor->mutex};
    monitor->waiters.notify_one();
}

extern "C" void Kotlin_Monitor_notifyAll(Monitor* monitor) noexcept {
    CallsCheckerIgnoreGuard guard;
    std::lock_guard lock{monitor->mutex};
    monitor->waiters.notify_all();
}

extern "C" Monitor* Kotlin_Monitor_allocate(ObjHeader*) {
    CallsCheckerIgnoreGuard guard;
    return new Monitor();
}

extern "C" void Kotlin_Monitor_destroy(Monitor* monitor) noexcept {
    CallsCheckerIgnoreGuard guard;
    delete monitor;
}
