/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <cstdio>

#include "Exceptions.h"
#include "KString.h"
#include "Memory.h"
#include "Natives.h"
#include "porting/Random.hpp"

extern "C" void Kotlin_Uuid_getRandomBytes(KRef byteArray, KInt size) {
    auto* bytes = reinterpret_cast<uint8_t*>(ByteArrayAddressOfElementAt(byteArray->array(), 0));
    int32_t error;
    {
        kotlin::ThreadStateGuard guard(kotlin::ThreadState::kNative);
        error = kotlin::porting::FillRandomBytes(bytes, size);
    }
    if (error != 0) {
        char message[128];
        std::snprintf(message, sizeof(message), "OS random byte generation failed with error %d", error);
        ObjHolder holder;
        CreateStringFromCString(message, holder.slot());
        ThrowIllegalStateExceptionWithMessage(holder.obj());
    }
}
