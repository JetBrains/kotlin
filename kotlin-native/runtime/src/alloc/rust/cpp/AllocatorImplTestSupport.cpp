/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "alloc/AllocatorTestSupport.hpp"

#include "gtest/gtest.h"
#include "mm/GlobalData.hpp"

using namespace kotlin;

void alloc::test_support::assertClear(Allocator& allocator) noexcept {
    allocator.TraverseAllocatedObjects([](ObjHeader* object) { ADD_FAILURE() << "Leaked object " << object; });
    allocator.TraverseAllocatedExtraObjects([](mm::ExtraObjectData* extra) { ADD_FAILURE() << "Leaked extra data " << extra; });
}

std::vector<ObjHeader*> alloc::test_support::allocatedObjects(mm::ThreadData&) noexcept {
    // The tracing tests inspect the shared heap only while all mutators are idle.
    // Finalized objects remain in their slots until the next collection.
    std::vector<ObjHeader*> result;
    mm::GlobalData::Instance().allocator().TraverseAllocatedObjects([&result](ObjHeader* object) {
        auto* extra = mm::ExtraObjectData::Get(object);
        if (!extra || !extra->getFlag(mm::ExtraObjectData::FLAGS_FINALIZED)) {
            result.push_back(object);
        }
    });
    return result;
}

void alloc::test_support::detachAndDestroyExtraObjectData(mm::ExtraObjectData& extra) noexcept {
    extra.ClearRegularWeakReferenceImpl();
    extra.UnlinkFromBaseObject();
    destroyExtraObjectData(extra);
}
