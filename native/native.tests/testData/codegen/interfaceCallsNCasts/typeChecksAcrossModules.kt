/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: lib.kt
package lib

interface Marker
open class Base
open class Middle : Base(), Marker

// MODULE: impl(lib)
// FILE: impl.kt
package impl

class Leaf : lib.Middle()

// MODULE: main(lib, impl)
// FILE: main.kt
import lib.*

import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainLeaf : Middle()

fun box(): String {
    val leaf: Any = impl.Leaf()
    val middle: Any = Middle()
    val own: Any = MainLeaf()

    // Checks in both directions: the cached class checked against the main module's hierarchy
    // and the main module's class checked against the cached one.
    assertTrue(leaf is Base, "impl.Leaf must be lib.Base")
    assertTrue(leaf is Middle, "impl.Leaf must be lib.Middle")
    assertTrue(leaf is Marker, "impl.Leaf must be lib.Marker")
    assertTrue(own is Base, "MainLeaf must be lib.Base")
    assertTrue(own is Middle, "MainLeaf must be lib.Middle")
    assertTrue(own is Marker, "MainLeaf must be lib.Marker")
    assertFalse(middle is impl.Leaf, "lib.Middle must not be impl.Leaf")
    assertFalse(middle is MainLeaf, "lib.Middle must not be MainLeaf")
    assertFalse(leaf is MainLeaf, "impl.Leaf must not be MainLeaf")

    return "OK"
}
