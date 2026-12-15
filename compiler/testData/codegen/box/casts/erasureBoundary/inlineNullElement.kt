// TARGET_BACKEND: WASM
// WITH_STDLIB
// A null where the substituted type isn't nullable throws a ClassCastException at the erasure boundary, like in KT-73931,
// rather than trapping where it's used. (The JVM throws a NullPointerException where it's used.)
@file:Suppress("UNCHECKED_CAST")

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

fun box() = expectCCE { var s = 0; (listOf<Any?>(null) as List<Data>).forEach { s += it.x }; s }
