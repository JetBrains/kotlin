/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

namespace kotlin::porting {

// Convert a return address to a PC inside the call instruction for line lookup.
// Addresses from signal handlers may require a different policy.
void* SourceInfoAddress(void* returnAddress) noexcept;

} // namespace kotlin::porting
