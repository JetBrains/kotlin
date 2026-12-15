// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB
// The result of an inline function is narrowed back to the substituted type when it is returned, also when it is read
// from a local `var` which is assigned erased values. One whose values all come from checked places, like the accumulator
// of a `fold`, still gets its elements checked.
@file:Suppress("UNCHECKED_CAST")

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

inline fun <T> List<T>.lastVia(): T {
    var x = this[0]
    for (i in indices) x = this[i]
    return x
}

inline fun <T, R> List<T>.foldVia(initial: R, f: (R, T) -> R): R {
    var acc = initial
    for (e in this) acc = f(acc, e)
    return acc
}

fun box(): String {
    val polluted = listOf<Any>(Data(1), "str") as List<Data>
    expectCCE { polluted.lastVia().x }.let { if (it != "OK") return "lastVia: $it" }
    expectCCE { polluted.foldVia(Data(0)) { a, d -> if (d.x > a.x) d else a }.x }.let { if (it != "OK") return "foldVia: $it" }
    val max = listOf(Data(1), Data(3), Data(2)).foldVia(Data(0)) { a, d -> if (d.x > a.x) d else a }.x
    if (max != 3) return "foldVia max: $max"
    return "OK"
}
