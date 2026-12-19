// LANGUAGE: +RichErrors
// WITH_STDLIB

import kotlin.test.assertEquals
import kotlin.test.assertIs

error class Err

interface I {
    fun f(x: String | Err): String
}

class Impl : I {
    override fun f(x: String | Err): String = if (x is String) x else "FAIL"
}

abstract class Base<T> {
    abstract fun put(x: T): String
}

class Derived : Base<String | Err>() {
    override fun put(x: String | Err): String = if (x is String) x else "FAIL"
}

open class Open {
    open fun g(): String | Err = Err()
}

class Override : Open() {
    override fun g(): String | Err = "g"
}

open class Wide {
    open fun h(): String | Err = Err()
}

class Narrow : Wide() {
    override fun h(): String = "h"
}

fun box(): String {
    val i: I = Impl()
    assertEquals("f", i.f("f"))

    val b: Base<String | Err> = Derived()
    assertEquals("put", b.put("put"))

    val o: Open = Override()
    assertEquals("g", assertIs<String>(o.g()))

    val w: Wide = Narrow()
    assertEquals("h", assertIs<String>(w.h()))

    return "OK"
}
