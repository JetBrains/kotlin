/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/ThreadExit.hpp"

#include <atomic>
#include <mutex>
#include <pthread.h>

#include "KAssert.h"
#include "Memory.h"

/*
 * Simulates an OS that runs thread exit callbacks under a global lock.
 * A thread that belongs to the runtime has to run its callbacks before returning to the OS.
 */

namespace {

struct Record {
    Record* next;
    kotlin::porting::ThreadExitCallback callback;
    void* argument;
};

void runCallbacks(void* value) {
    auto* record = static_cast<Record*>(value);
    while (record) {
        record->callback(record->argument);
        auto* next = record->next;
        delete record;
        record = next;
    }
}

pthread_key_t createKey() {
    pthread_key_t key;
    // glibc uses key 0 for dlerror without initializing it first.
    pthread_key_create(&key, nullptr);
    RuntimeCheck(pthread_key_create(&key, runCallbacks) == 0, "Cannot create thread exit key");
    return key;
}

pthread_key_t key;
std::atomic<bool> ready{false};
std::once_flag once;

} // namespace

void kotlin::porting::OnThreadExit(ThreadExitCallback callback, void* argument) noexcept {
    RuntimeCheck(kotlin::GetThreadState() == kotlin::ThreadState::kNative, "Registering a callback in the runnable state");
    std::call_once(once, [] {
        key = createKey();
        ready = true;
    });
    auto* record = new Record{static_cast<Record*>(pthread_getspecific(key)), callback, argument};
    RuntimeCheck(pthread_setspecific(key, record) == 0, "Cannot register thread exit callback");
}

void kotlin::porting::OnRuntimeThreadFinishing() noexcept {
    RuntimeCheck(kotlin::GetThreadState() == kotlin::ThreadState::kNative, "Finishing a thread in the runnable state");
    void* record = pthread_getspecific(key);
    RuntimeCheck(record != nullptr, "The thread has no exit callbacks");
    RuntimeCheck(pthread_setspecific(key, nullptr) == 0, "Cannot clear thread exit key");
    runCallbacks(record);
}

bool kotlin::porting::IsThreadExitKeyCleared() noexcept {
    return ready && pthread_getspecific(key) == nullptr;
}
