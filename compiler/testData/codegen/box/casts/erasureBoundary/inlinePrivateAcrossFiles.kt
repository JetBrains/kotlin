// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB

// FILE: a.kt
// A private inline function inlined into another file through an internal one.
class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

private inline fun <T> List<T>.eachPrivate(f: (T) -> Unit) { for (e in this) f(e) }

internal inline fun List<Data>.sumX(): Int { var s = 0; eachPrivate { s += it.x }; return s }

// FILE: b.kt
@file:Suppress("UNCHECKED_CAST")

fun box() = expectCCE { (listOf<Any>("str") as List<Data>).sumX() }
