// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB
// The inliner erases the type parameters of the classes enclosing an inline function too, not only its own.
@file:Suppress("UNCHECKED_CAST")

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

class Box<T>(val items: List<T>) {
    inline fun each(f: (T) -> Unit) { for (i in items) f(i) }
}

fun box() = expectCCE { var s = 0; (Box<Any>(listOf("str")) as Box<Data>).each { s += it.x }; s }
