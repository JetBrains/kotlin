/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "Memory.h"

#ifdef KONAN_RUST_RUNTIME
#include <type_traits>

// The compiler imports _ZTI18ExceptionObjHolder for its typed landing pads.
// Keep the type identity and the methods used by native catches, but let
// the platform unwinder allocate and Rust initialize the entire payload.
static_assert(std::is_trivial_v<ExceptionObjHolder> && std::is_standard_layout_v<ExceptionObjHolder>);
static_assert(sizeof(ExceptionObjHolder) == sizeof(void*) && alignof(ExceptionObjHolder) == alignof(void*));
static_assert(offsetof(ExceptionObjHolder, stableHandle) == 0);

extern "C" void RUNTIME_NORETURN Kotlin_Rust_throwUnchecked(ObjHeader* exception);
extern "C" ObjHeader* Kotlin_Rust_refTarget(const void* handle) noexcept;

void ExceptionObjHolder::Throw(ObjHeader* exception) {
    Kotlin_Rust_throwUnchecked(exception);
}

ObjHeader* ExceptionObjHolder::GetExceptionObject() noexcept {
    return Kotlin_Rust_refTarget(stableHandle);
}
#else
#include "ExternalRCRef.hpp"

using namespace kotlin;

// Define the destructor here to make it the "key function" for ExceptionObjHolder.
// This ensures the typeinfo (__ZTI18ExceptionObjHolder) is emitted in this translation
// unit with proper linkage and visibility, rather than as a weak symbol in every TU.
ExceptionObjHolder::~ExceptionObjHolder() = default;

namespace {

class ExceptionObjHolderImpl : public ExceptionObjHolder, private Pinned {
public:
    explicit ExceptionObjHolderImpl(ObjHeader* obj) noexcept : ref_(obj) {}

    ObjHeader* obj() noexcept { return *ref_; }

private:
    mm::OwningExternalRCRef ref_;
};

} // namespace

// static
RUNTIME_NORETURN void ExceptionObjHolder::Throw(ObjHeader* exception) {
    throw ExceptionObjHolderImpl(exception);
}

ObjHeader* ExceptionObjHolder::GetExceptionObject() noexcept {
    return static_cast<ExceptionObjHolderImpl*>(this)->obj();
}
#endif
