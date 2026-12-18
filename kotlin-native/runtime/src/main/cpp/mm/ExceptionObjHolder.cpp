/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "Memory.h"

#include "ExternalRCRef.hpp"

using namespace kotlin;

// Define the destructor here to make it the "key function" for ExceptionObjHolder.
// This ensures the typeinfo (__ZTI18ExceptionObjHolder) is emitted in this translation
// unit with proper linkage and visibility, rather than as a weak symbol in every TU.
ExceptionObjHolder::~ExceptionObjHolder() = default;

#ifdef KONAN_RUST_RUNTIME
extern "C" mm::RawExternalRCRef* CreateStablePointer(KRef);
extern "C" void DisposeStablePointer(mm::RawExternalRCRef*);
extern "C" KRef Kotlin_Rust_refTarget(mm::RawExternalRCRef*) noexcept;
#endif

namespace {

class ExceptionObjHolderImpl : public ExceptionObjHolder, private Pinned {
public:
#ifdef KONAN_RUST_RUNTIME
    // std::exception_ptr can outlive the throwing thread. Its last owner
    // releases the root even when it is foreign to the Kotlin runtime.
    explicit ExceptionObjHolderImpl(ObjHeader* obj) noexcept : ref_(CreateStablePointer(obj)) {}
    ~ExceptionObjHolderImpl() override { DisposeStablePointer(ref_); }

    ObjHeader* obj() noexcept { return Kotlin_Rust_refTarget(ref_); }

private:
    mm::RawExternalRCRef* const ref_;
#else
    explicit ExceptionObjHolderImpl(ObjHeader* obj) noexcept : ref_(obj) {}

    ObjHeader* obj() noexcept { return *ref_; }

private:
    mm::OwningExternalRCRef ref_;
#endif
};

} // namespace

#ifdef KONAN_RUST_RUNTIME
// Inline the typed throw into the compiler entry point at bitcode link
// time. A forwarding call would leave another frame for the unwinder.
extern "C" ALWAYS_INLINE void RUNTIME_NORETURN Kotlin_Rust_throw(KRef exception) {
    throw ExceptionObjHolderImpl(exception);
}
#endif

// static
RUNTIME_NORETURN void ExceptionObjHolder::Throw(ObjHeader* exception) {
    throw ExceptionObjHolderImpl(exception);
}

ObjHeader* ExceptionObjHolder::GetExceptionObject() noexcept {
    return static_cast<ExceptionObjHolderImpl*>(this)->obj();
}
