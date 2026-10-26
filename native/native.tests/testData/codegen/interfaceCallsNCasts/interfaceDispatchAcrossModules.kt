/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: lib.kt
package lib

interface Greeter {
    fun greet(): String
}

class CachedGreeter : Greeter {
    override fun greet() = "cached"
}

// MODULE: impl(lib)
// FILE: impl.kt
package impl

class SecondGreeter : lib.Greeter {
    override fun greet() = "second"
}

// MODULE: main(lib, impl)
// FILE: main.kt
import lib.Greeter

import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MainGreeter : Greeter {
    override fun greet() = "main"
}

fun box(): String {
    // The interface, one implementation and the call site are in three different modules,
    // so the itable slot read by the call can only be assigned by the final link.
    val greeters: List<Greeter> = listOf(lib.CachedGreeter(), impl.SecondGreeter(), MainGreeter())
    assertEquals("cached second main", greeters.joinToString(" ") { it.greet() })
    assertTrue(greeters.all { it is Greeter })

    return "OK"
}
