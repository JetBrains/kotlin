/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// TARGET_BACKEND: NATIVE
// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: cinterop
// FILE: cinterop.def
---
struct Point {
    int x;
    int y;
};

// MODULE: lib(cinterop)
// FILE: lib.kt
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("DEPRECATION_ERROR")

import cinterop.*

// The object is referenced from the cached library, but its class belongs to the cinterop library,
// whose cache is a piece of the class hierarchy of its own.
fun getPointType(): Any = Point

// MODULE: main(cinterop, lib)
// FILE: main.kt
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("DEPRECATION_ERROR")

import cinterop.*

import kotlin.test.assertFalse
import kotlin.test.assertTrue

fun box(): String {
    val fromCache: Any = getPointType()
    val fromMain: Any = Point

    // The very same class, reached through a cache and without one, must still be one:
    // the checks compare against the interval the final link assigned to the cinterop class.
    assertTrue(fromCache is Point.Companion)
    assertTrue(fromMain is Point.Companion)
    assertTrue(fromCache === fromMain)
    assertFalse(Any() is Point.Companion)

    return "OK"
}
