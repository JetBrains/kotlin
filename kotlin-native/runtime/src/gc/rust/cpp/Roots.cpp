/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <cinttypes>

#include "gc/GCStatistics.hpp"
#include "mm/ExternalRCRefRegistry.hpp"
#include "mm/GlobalsRegistry.hpp"
#include "mm/ThreadData.hpp"

using namespace kotlin;

struct RustThreadRootCounts {
    uint64_t stack;
    uint64_t tls;
};

extern "C" bool Kotlin_rust_gc_logThreadRootsEnabled() noexcept {
    return logging::internal::enabled(logging::Level::kDebug, {kTagGC});
}

extern "C" void Kotlin_rust_gc_logThreadRoots(gc::GCHandle* handle, mm::ThreadData* thread, RustThreadRootCounts counts) noexcept {
    GCLogDebug(
            handle->getEpoch(), "Collected root set for thread #%" PRIuPTR ": stack=%" PRIu64 " tls=%" PRIu64,
            thread->threadId(), counts.stack, counts.tls);
}

extern "C" void Kotlin_rust_gc_reportThreadRoots(gc::GCHandle* handle, RustThreadRootCounts counts) noexcept {
    handle->threadRootSetCollected(counts.tls, counts.stack);
}

extern "C" uint64_t Kotlin_rust_gc_scanGlobals(void* work, const mm::GlobalsRegistry::Block* head) noexcept;
extern "C" uint64_t Kotlin_rust_gc_scanStableRoots(void* work, mm::ExternalRCRefImpl* head, mm::ExternalRCRefImpl* tail) noexcept;

extern "C" void Kotlin_rust_gc_visitGlobals(gc::GCHandle* handle, void* work) noexcept {
    auto scope = handle->collectGlobalRoots();
    auto& registry = mm::ExternalRCRefRegistry::instance();
    scope.addStableRoots(Kotlin_rust_gc_scanStableRoots(work, registry.rootsHead(), registry.rootsTail()));
    scope.addGlobalRoots(Kotlin_rust_gc_scanGlobals(work, mm::GlobalsRegistry::Instance().LockForIter().head));
}
