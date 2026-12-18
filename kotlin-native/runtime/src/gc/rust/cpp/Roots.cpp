/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <array>
#include <cinttypes>

#include "gc/GCStatistics.hpp"
#include "mm/ExternalRCRefRegistry.hpp"
#include "mm/GlobalsRegistry.hpp"
#include "mm/ThreadData.hpp"
#include "mm/ThreadRegistry.hpp"

using namespace kotlin;

struct RustThreadRootCounts {
    uint64_t stack;
    uint64_t tls;
};

extern "C" RustThreadRootCounts Kotlin_rust_gc_scanThread(
        void* snapshot, const FrameOverlay* frame, ObjHeader* const* tls, size_t tlsSize) noexcept;

extern "C" void Kotlin_rust_gc_scanThreads(void* snapshot, gc::GCHandle* handle) noexcept {
    // Registration must stay locked while Rust borrows the frames and TLS.
    // Publish before the marker starts scanning the global and external roots.
    for (auto& thread : mm::ThreadRegistry::Instance().LockForIter()) {
        thread.Publish();
        auto& tls = thread.tls();
        auto counts = Kotlin_rust_gc_scanThread(snapshot, thread.shadowStack().getCurrentFrame(), tls.data(), tls.size());
        GCLogDebug(
                handle->getEpoch(), "Collected root set for thread #%" PRIuPTR ": stack=%" PRIu64 " tls=%" PRIu64,
                thread.threadId(), counts.stack, counts.tls);
    }
}

extern "C" void Kotlin_rust_gc_reportThreadRoots(gc::GCHandle* handle, RustThreadRootCounts counts) noexcept {
    handle->threadRootSetCollected(counts.tls, counts.stack);
}

extern "C" uint64_t Kotlin_rust_gc_scanGlobalSlots(void* work, ObjHeader** const* slots, size_t count) noexcept;
extern "C" uint64_t Kotlin_rust_gc_scanStableRoots(void* work, mm::ExternalRCRefImpl* head, mm::ExternalRCRefImpl* tail) noexcept;

extern "C" void Kotlin_rust_gc_visitGlobals(gc::GCHandle* handle, void* work) noexcept {
    auto scope = handle->collectGlobalRoots();
    // Let Rust reopen native releases before we wait for the globals lock.
    auto& registry = mm::ExternalRCRefRegistry::instance();
    scope.addStableRoots(Kotlin_rust_gc_scanStableRoots(work, registry.rootsHead(), registry.rootsTail()));

    // Expose slots in batches without depending on the C++ list representation.
    auto globals = mm::GlobalsRegistry::Instance().LockForIter();
    std::array<ObjHeader**, 128> slots;
    size_t count = 0;
    for (auto* slot : globals) {
        slots[count++] = slot;
        if (count == slots.size()) {
            scope.addGlobalRoots(Kotlin_rust_gc_scanGlobalSlots(work, slots.data(), count));
            count = 0;
        }
    }
    if (count != 0) {
        scope.addGlobalRoots(Kotlin_rust_gc_scanGlobalSlots(work, slots.data(), count));
    }
}
