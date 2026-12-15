// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB
// The result of an inline function is narrowed back to the substituted type when it is returned, also when it is read
// from a local variable.
@file:Suppress("UNCHECKED_CAST")

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

inline fun <T> List<T>.firstVia(): T { val x = this[0]; return x }

fun box() = expectCCE { (listOf<Any>("str") as List<Data>).firstVia().x }
