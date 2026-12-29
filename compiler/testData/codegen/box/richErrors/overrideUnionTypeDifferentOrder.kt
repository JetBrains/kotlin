// ISSUE: KT-92211
// LANGUAGE: +RichErrors

import kotlin.test.assertEquals

error class Err
error class Err2

interface I {
    fun foo(x: String | Err | Err2): String
    fun bar(x: String? | Err | Err2): String
}

class C : I {
    override fun foo(x: String | Err2 | Err): String = if (x is String) x else "FAIL"
    override fun bar(x: String? | Err2 | Err): String = if (x == null) "OK" else "FAIL"
}

fun box(): String {
    val c = C()
    assertEquals("OK", c.foo("OK"))
    assertEquals("OK", (c as I).foo("OK"))
    assertEquals("OK", c.bar(null))
    assertEquals("OK", (c as I).bar(null))
    return "OK"
}
