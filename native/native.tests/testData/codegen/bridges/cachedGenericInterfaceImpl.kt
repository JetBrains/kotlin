/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: lib
// FILE: lib.kt

interface Value<T> {
    fun value(): T
}

class LibValue : Value<Int> {
    override fun value(): Int = 42
}

// This call site is compiled into the cache together with the bridge of LibValue:
// the itable slot it reads through can only be laid out by the final link.
fun callValue(value: Value<Int>): Int = value.value()

// MODULE: main(lib)
// FILE: main.kt

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainValue : Value<Int> {
    override fun value(): Int = 43
}

fun box(): String {
    val values = listOf<Value<Int>>(LibValue(), MainValue())

    // Dispatch at a call site inside the cached code and at one here,
    // through receivers from both sides of the cache boundary.
    assertEquals(listOf(42, 43), values.map { callValue(it) })
    assertEquals(listOf(42, 43), values.map { it.value() })

    // Checks against the interface and against implementations
    // living on both sides of the cache boundary.
    assertTrue(values.all { it is Value<*> })
    assertTrue(LibValue() is LibValue)
    assertFalse(values[0] is MainValue)
    assertFalse(values[1] is LibValue)

    return "OK"
}
