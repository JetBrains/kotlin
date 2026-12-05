// LANGUAGE: +RichErrors
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt

error class Err

inline value class Meters(val value: Long)

fun bar(y: Meters): String = "m ${y.value}"

fun foo(x: String | Err, y: Meters): String = if (x is String) "union ${y.value}" else "err ${y.value}"

suspend fun suspendFoo(x: String | Err, y: Meters): String = if (x is String) "suspend ${y.value}" else "err ${y.value}"

// MODULE: main(lib)
// FILE: main.kt

import kotlin.coroutines.*
import kotlin.test.assertEquals

fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

fun box(): String {
    assertEquals("m 7", bar(Meters(7)))
    assertEquals("union 42", foo("a", Meters(42)))
    assertEquals("suspend 5", runSuspend { suspendFoo("a", Meters(5)) })
    return "OK"
}
