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

    // During teardown the key holds a temporary list head with no callback.
    bool isDraining() const noexcept { return callback == nullptr; }
};

pthread_key_t terminationKey;
pthread_once_t once = PTHREAD_ONCE_INIT;
std::atomic<bool> ready{false};

void onThreadExit(void* value) {
    // POSIX clears the key before invoking its destructor. Collect new
    // registrations separately so the calls checker continues to recognize
    // teardown until all callbacks from this pass have run.
    DestructorRecord pending{};
    RuntimeCheck(pthread_setspecific(terminationKey, &pending) == 0, "Cannot start thread exit callbacks");
    auto* record = static_cast<DestructorRecord*>(value);
    while (record) {
        record->callback(record->argument);
        auto* next = record->next;
        std::free(record);
        record = next;
    }
    // Leave any new registrations to the next POSIX destructor iteration.
    RuntimeCheck(pthread_setspecific(terminationKey, pending.next) == 0, "Cannot finish thread exit callbacks");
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
    RuntimeCheck(callback != nullptr, "Missing thread exit callback");
    pthread_once(&once, initThreadExit);
    auto* record = static_cast<DestructorRecord*>(std::malloc(sizeof(DestructorRecord)));
    RuntimeCheck(record != nullptr, "Cannot allocate thread exit record");
    auto* head = static_cast<DestructorRecord*>(pthread_getspecific(terminationKey));
    if (head && head->isDraining()) {
        *record = {head->next, callback, argument};
        head->next = record;
    } else {
        *record = {head, callback, argument};
        RuntimeCheck(pthread_setspecific(terminationKey, record) == 0, "Cannot register thread exit callback");
    }
}

// Destructors of pthread keys run without global locks.
void kotlin::porting::OnRuntimeThreadFinishing() noexcept {}

bool kotlin::porting::IsThreadExitKeyCleared() noexcept {
    if (!ready.load(std::memory_order_acquire)) return false;
    auto* head = static_cast<DestructorRecord*>(pthread_getspecific(terminationKey));
    return !head || head->isDraining();
}
