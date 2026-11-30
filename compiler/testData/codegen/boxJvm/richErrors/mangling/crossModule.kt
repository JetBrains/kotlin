// LANGUAGE: +RichErrors
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt

error class Err

fun foo(x: String | Err): String = "union"
fun foo(x: Any): String = "any"

fun produce(ok: Boolean): String | Err = if (ok) "OK" else Err()

class C {
    fun member(x: String | Err): String = if (x is String) x else "FAIL"
    val prop: String | Err get() = "prop"
}

interface I {
    fun f(x: String | Err): String
}

open class Open {
    open fun g(): String | Err = Err()
}

// MODULE: main(lib)
// FILE: main.kt

import kotlin.test.assertEquals
import kotlin.test.assertIs

class Impl : I {
    override fun f(x: String | Err): String = if (x is String) x else "FAIL"
}

class Override : Open() {
    override fun g(): String | Err = "g"
}

fun box(): String {
    assertEquals("union", foo("a"))
    assertEquals("any", foo(1))
    assertIs<Err>(produce(false))
    assertEquals("member", C().member("member"))
    assertEquals("prop", assertIs<String>(C().prop))

    val i: I = Impl()
    assertEquals("f", i.f("f"))

    val o: Open = Override()
    assertEquals("g", assertIs<String>(o.g()))

    val r = produce(true)
    return if (r is String) r else "FAIL 8"
}
