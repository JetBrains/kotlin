/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#pragma once

namespace kotlin::porting {

// Optional instructions available to all runtime threads. Use false for
// unknown features. This cannot disable instructions in the compiler's
// baseline target or turn on code that was not compiled for this target.
struct CpuFeatures {
    bool sse41 = false;
    bool avx2 = false;
    bool neon = false;
};

// Read-only after startup. Detection must work before Kotlin initialization.
extern const CpuFeatures cpuFeatures;

} // namespace kotlin::porting
