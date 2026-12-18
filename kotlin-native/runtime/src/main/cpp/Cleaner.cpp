/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "Cleaner.h"

#include "ExternalRCRef.hpp"
#include "Memory.h"

using namespace kotlin;

// Defined in RuntimeUtils.kt
extern "C" void Kotlin_internal_executeAndRelease(mm::RawExternalRCRef* cleanerAction);

namespace {

struct CleanerImpl {
    ObjHeader header;
    mm::RawExternalRCRef* cleanerStablePtr;
};

} // namespace

#ifdef KONAN_RUST_RUNTIME
static_assert(sizeof(CleanerImpl) == 2 * sizeof(void*) && offsetof(CleanerImpl, cleanerStablePtr) == sizeof(void*));

// Keep exceptions from the Kotlin action on the C++ side of the Rust ABI.
extern "C" void Kotlin_Rust_executeCleaner(mm::RawExternalRCRef* cleanerAction) noexcept {
    try {
#else
RUNTIME_NOTHROW void DisposeCleaner(KRef thiz) {
    try {
        mm::RawExternalRCRef* cleanerAction = reinterpret_cast<CleanerImpl*>(thiz)->cleanerStablePtr;
#endif
        Kotlin_internal_executeAndRelease(cleanerAction);
    } catch (...) {
        // A trick to terminate with unhandled exception. This will print a stack trace
        // and write to iOS crash log.
        std::terminate();
    }
}
