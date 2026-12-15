// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB
// The result of an inline function is narrowed back to the substituted type when it is returned, also when it isn't
// the direct result of a call (here an `if` in the body of `getOrElse`).
@file:Suppress("UNCHECKED_CAST")

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

fun box() = expectCCE { (listOf<Any>("str") as List<Data>).getOrElse(0) { Data(1) }.x }
