/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/ThreadExit.hpp"

#include <atomic>
#include <cstdlib>
#include <pthread.h>

#include "KAssert.h"

namespace {

struct DestructorRecord {
    DestructorRecord* next;
    kotlin::porting::ThreadExitCallback callback;
    void* argument;
};

pthread_key_t terminationKey;
pthread_once_t once = PTHREAD_ONCE_INIT;
std::atomic<bool> ready{false};

void onThreadExit(void* value) {
    // POSIX clears the key before invoking its destructor.
    auto* record = static_cast<DestructorRecord*>(value);
    while (record) {
        record->callback(record->argument);
        auto* next = record->next;
        std::free(record);
        record = next;
    }
}

void initThreadExit() {
#if defined(__GLIBC__)
    // Reserve key 0 to avoid collisions with glibc's uninitialized dlerror key.
    pthread_key_t dummy;
    pthread_key_create(&dummy, nullptr);
#endif
    RuntimeCheck(pthread_key_create(&terminationKey, onThreadExit) == 0, "Cannot create thread exit key");
    ready.store(true, std::memory_order_release);
}

} // namespace

void kotlin::porting::OnThreadExit(ThreadExitCallback callback, void* argument) noexcept {
    pthread_once(&once, initThreadExit);
    auto* record = static_cast<DestructorRecord*>(std::malloc(sizeof(DestructorRecord)));
    RuntimeCheck(record != nullptr, "Cannot allocate thread exit record");
    record->next = static_cast<DestructorRecord*>(pthread_getspecific(terminationKey));
    record->callback = callback;
    record->argument = argument;
    RuntimeCheck(pthread_setspecific(terminationKey, record) == 0, "Cannot register thread exit callback");
}

// Destructors of pthread keys run without global locks.
void kotlin::porting::OnRuntimeThreadFinishing() noexcept {}

bool kotlin::porting::IsThreadExitKeyCleared() noexcept {
    return ready.load(std::memory_order_acquire) && pthread_getspecific(terminationKey) == nullptr;
}
