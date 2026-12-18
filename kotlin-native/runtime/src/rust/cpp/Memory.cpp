/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "Memory.h"
#include "mm/ThreadRegistry.hpp"
#include "mm/ThreadState.hpp"

using namespace kotlin;

// lib.rs reads these fields directly, including from compiler-emitted constants.
static_assert(sizeof(ObjHeader) == 8 && OBJECT_TAG_MASK == 3);
static_assert(sizeof(ArrayHeader) == 16 && offsetof(ArrayHeader, count_) == 8);
static_assert(sizeof(FrameOverlay) == 16 && offsetof(FrameOverlay, parameters) == 8 && offsetof(FrameOverlay, count) == 12);
static_assert(sizeof(InterfaceTableRecord) == 16 && offsetof(InterfaceTableRecord, id) == 0);
static_assert(offsetof(TypeInfo, typeInfo_) == 0);
static_assert(offsetof(TypeInfo, instanceSize_) == 20);
static_assert(offsetof(TypeInfo, superType_) == 24);
static_assert(offsetof(TypeInfo, objOffsets_) == 32);
static_assert(offsetof(TypeInfo, objOffsetsCount_) == 40);
static_assert(offsetof(TypeInfo, implementedInterfaces_) == 48);
static_assert(offsetof(TypeInfo, implementedInterfacesCount_) == 56);
static_assert(offsetof(TypeInfo, packageName_) == 72);
static_assert(offsetof(TypeInfo, relativeName_) == 80);
static_assert(offsetof(TypeInfo, flags_) == 88);
static_assert(offsetof(TypeInfo, classId_) == 92);
#if KONAN_TYPE_INFO_HAS_WRITABLE_PART
static_assert(offsetof(TypeInfo, associatedObjects) == 104);
#else
static_assert(offsetof(TypeInfo, associatedObjects) == 96);
#endif
static_assert(TF_INTERFACE == 4 && TF_REFLECTION_SHOW_PKG_NAME == 256 && TF_REFLECTION_SHOW_REL_NAME == 512);

// Stable no_std Rust has no compiler TLS primitive. Expose just the
// address so LLVM can fold the load/store into the caller at link time.
extern "C" ALWAYS_INLINE mm::ThreadData** Kotlin_Rust_threadSlot() noexcept {
    return mm::ThreadRegistry::CurrentThreadSlot();
}

extern "C" void Kotlin_Rust_checkThreadState(mm::ThreadData* thread, ThreadState expected) noexcept {
    AssertThreadState(thread, expected);
}

extern "C" void Kotlin_Rust_threadAssertion(const char* message) noexcept {
    RuntimeAssert(false, "%s", message);
}

extern "C" void Kotlin_Rust_frameMismatch(FrameOverlay* expected, FrameOverlay* current) noexcept {
    RuntimeAssert(false, "Frame is expected to be %p, but current frame is %p", expected, current);
}
