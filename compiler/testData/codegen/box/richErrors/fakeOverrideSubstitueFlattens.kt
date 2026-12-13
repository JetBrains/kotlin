// LANGUAGE: +RichErrors
// DUMP_IR

import kotlin.test.assertEquals

error class E1
error class E2

var log = ""

open class A<T, E: RichError> {
    fun foo(x: T | E1) { log += "foo($x);" }
    fun bar(x: Int | E) { log += "bar($x);" }
}

class B : A<Int | E2, E1 | E2>()

fun box(): String {
    val b = B()
    b.foo(42)
    b.foo(E1())
    b.foo(E2())
    b.bar(42)
    b.bar(E1())
    b.bar(E2())
    if (log != "foo(42);foo(E1());foo(E2());bar(42);bar(E1());bar(E2());") return "Fail"
    return "OK"
}
