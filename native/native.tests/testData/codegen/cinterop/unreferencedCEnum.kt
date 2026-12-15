/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the license/LICENSE.txt file.
 */

// TARGET_BACKEND: NATIVE
// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// The cinterop stubs are compiled into the final link, so the class of the enum below is recorded in
// the whole-program class hierarchy even though no Kotlin code ever mentions it: its type info is
// pruned as dead code, but the records alone still describe it. The interface lookup table of such
// a class must not be laid out: it would point at the interface vtables of the class, and those were
// pruned away together with its type info, so the link would fail on undefined symbols. See
// createGlobalHierarchyStructures, which lays a table out only for a class whose code the binary
// really contains.

// MODULE: cinterop
// FILE: cinterop.def
---
enum UnreferencedEnum {
    UNUSED_VALUE,
};

// MODULE: main(cinterop)
// FILE: main.kt
fun box(): String = "OK"
