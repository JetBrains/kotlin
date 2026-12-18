/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "mm/Weak.hpp"

#include "ExternalRCRef.hpp"
#include "mm/ExtraObjectData.hpp"
#include "mm/ThreadState.hpp"
#include "Types.h"

using namespace kotlin;

extern "C" {
#ifdef KONAN_RUST_RUNTIME
OBJ_GETTER(Kotlin_Rust_regularWeak, ObjHeader*) noexcept;
#else
OBJ_GETTER(makeRegularWeakReferenceImpl, KRef, void*);
#endif
}

namespace {

struct RegularWeakReferenceImpl {
    ObjHeader header;
    mm::RawExternalRCRef* weakRef;
    void* referred;
};

#ifdef KONAN_RUST_RUNTIME
static_assert(sizeof(RegularWeakReferenceImpl) == 3 * sizeof(void*));
static_assert(offsetof(RegularWeakReferenceImpl, weakRef) == sizeof(void*));
static_assert(offsetof(RegularWeakReferenceImpl, referred) == 2 * sizeof(void*));
#endif

RegularWeakReferenceImpl* asRegularWeakReferenceImpl(ObjHeader* weakRef) noexcept {
    return reinterpret_cast<RegularWeakReferenceImpl*>(weakRef);
}

} // namespace

OBJ_GETTER(mm::createRegularWeakReferenceImpl, ObjHeader* object) noexcept {
    auto* thread = mm::ThreadRegistry::Instance().CurrentThreadData();
    AssertThreadState(thread, ThreadState::kRunnable);

#ifdef KONAN_RUST_RUNTIME
    RETURN_RESULT_OF(Kotlin_Rust_regularWeak, object);
#else
    auto& extraObject = mm::ExtraObjectData::GetOrInstall(object);
    if (auto* weakRef = extraObject.GetRegularWeakReferenceImpl()) {
        RETURN_OBJ(weakRef);
    }
    ObjHolder holder;
    auto* weakRef = makeRegularWeakReferenceImpl(object, object, holder.slot());
    auto* setWeakRef = extraObject.GetOrSetRegularWeakReferenceImpl(object, weakRef);
    RETURN_OBJ(setWeakRef);
#endif
}

#ifndef KONAN_RUST_RUNTIME
void mm::disposeRegularWeakReferenceImpl(ObjHeader* weakRef) noexcept {
    mm::disposeExternalRCRef(asRegularWeakReferenceImpl(weakRef)->weakRef);
}
#endif

ObjHeader* mm::regularWeakReferenceImplBaseObjectUnsafe(ObjHeader* weakRef) noexcept {
    return static_cast<ObjHeader*>(asRegularWeakReferenceImpl(weakRef)->referred);
}
