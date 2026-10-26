/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: lib.kt

// A class nothing outside this library can name: the interval it is checked by,
// and the interface id its subtypes are probed with, are assigned by the compilation
// producing the final binary, and can only arrive there through this cache's own
// piece of the class hierarchy.
private open class Hidden {
    val tag = "hidden"
}

private class SubHidden : Hidden()

private interface Secret {
    val code: Int
}

private class OpenSecret(override val code: Int) : Secret

private fun secretCode(secret: Secret): Int = secret.code

fun makeHidden(): Any = SubHidden()

fun makeSecret(): Any = OpenSecret(7)

fun describe(value: Any): String = when (value) {
    is Hidden -> value.tag
    is Secret -> secretCode(value).toString()
    else -> "other"
}

fun isHidden(value: Any): Boolean = value is Hidden

// MODULE: main(lib)
// FILE: main.kt

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainOpen

fun box(): String {
    val hidden: Any = makeHidden()
    val secret: Any = makeSecret()

    // The checks themselves run inside the cached code.
    assertEquals("hidden", describe(hidden))
    assertEquals("7", describe(secret))
    assertEquals("other", describe(Any()))
    assertEquals("other", describe(MainOpen()))

    assertTrue(isHidden(hidden))
    assertFalse(isHidden(secret))
    assertFalse(isHidden("a string is no hidden class either"))

    return "OK"
}
