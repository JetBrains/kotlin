// LANGUAGE: +RichErrors
// WITH_STDLIB

import kotlin.coroutines.*
import kotlin.test.assertEquals

error class Err

fun foo(x: Int | Err): String = "Int | Err"
fun foo(x: String | Err): String = "String | Err"
fun foo(x: Any): String = "any"

suspend fun <T> genericSuspend(x: Int | Err, t: T): String = "Int | Err"
suspend fun <T> genericSuspend(x: String | Err, t: T): String = "String | Err"

class C {
    fun foo(x: String | Err): String = "union"
    fun foo(x: Any): String = "any"
}

fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

fun box(): String {
    assertEquals("Int | Err", foo(1))
    assertEquals("String | Err", foo("a"))
    assertEquals("any", foo(C()))

    assertEquals("union", C().foo("a"))
    assertEquals("any", C().foo(1))

    assertEquals("Int | Err", runSuspend { genericSuspend(42, 1) })
    assertEquals("String | Err", runSuspend { genericSuspend("a", 1) })

    return "OK"
}
