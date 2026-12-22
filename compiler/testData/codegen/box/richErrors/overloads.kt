// LANGUAGE: +RichErrors
// WITH_STDLIB

import kotlin.test.assertEquals

class C {
    fun foo(x: String | RichError): String = "String"
    fun foo(x: Int | RichError): String = "Int"
}

fun box(): String {
    assertEquals("String", C().foo("hello"))
    assertEquals("Int", C().foo(42))
    return "OK"
}
