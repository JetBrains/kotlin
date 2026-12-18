/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/GlobalsRegistry.hpp"

#include <iterator>

#include "mm/GlobalData.hpp"
#include "mm/ThreadData.hpp"

using namespace kotlin;

#ifdef KONAN_RUST_RUNTIME
extern "C" void Kotlin_Rust_addGlobal(mm::GlobalsRegistry::Pending* pending, ObjHeader** slot) noexcept;
extern "C" void Kotlin_Rust_publishGlobals(mm::GlobalsRegistry::Pending* pending) noexcept;
extern "C" void Kotlin_Rust_freeGlobals(mm::GlobalsRegistry::Block* blocks) noexcept;
extern "C" void Kotlin_Rust_clearPendingGlobals(mm::GlobalsRegistry::Pending* pending) noexcept;

void mm::GlobalsRegistry::ThreadQueue::Insert(ObjHeader** location) noexcept {
    Kotlin_Rust_addGlobal(pending_, location);
}

void mm::GlobalsRegistry::ThreadQueue::Publish() noexcept {
    Kotlin_Rust_publishGlobals(pending_);
}

void mm::GlobalsRegistry::ThreadQueue::ClearForTests() noexcept {
    Kotlin_Rust_clearPendingGlobals(pending_);
}

void mm::GlobalsRegistry::ClearForTests() noexcept {
    Kotlin_Rust_freeGlobals(head_.exchange(nullptr, std::memory_order_relaxed));
}

mm::GlobalsRegistry::~GlobalsRegistry() {
    ClearForTests();
}
#else
mm::GlobalsRegistry::~GlobalsRegistry() = default;
#endif

// static
mm::GlobalsRegistry& mm::GlobalsRegistry::Instance() noexcept {
    return GlobalData::Instance().globalsRegistry();
}

void mm::GlobalsRegistry::RegisterStorageForGlobal(mm::ThreadData* threadData, ObjHeader** location) noexcept {
    threadData->globalsThreadQueue().Insert(location);
}

void mm::GlobalsRegistry::ProcessThread(mm::ThreadData* threadData) noexcept {
    threadData->globalsThreadQueue().Publish();
}

mm::GlobalsRegistry::GlobalsRegistry() = default;
