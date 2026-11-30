// LANGUAGE: +RichErrors
// WITH_REFLECT

// Kotlin reflection must resolve and invoke the mangled JVM methods behind these callables,
// including through the `$default` stubs when default arguments are omitted.

import kotlin.coroutines.*
import kotlin.reflect.full.callSuspendBy
import kotlin.test.assertEquals
import kotlin.test.assertIs

error class Err

fun topLevel(x: String | Err = "O"): String = if (x is String) x else "FAIL"

fun returnsUnion(x: String = "K"): String | Err = x

suspend fun suspendTopLevel(x: String | Err = "O"): String = if (x is String) x else "FAIL"

class C {
    fun member(x: String | Err = "O"): String = if (x is String) x else "FAIL"
}

fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

fun box(): String {
    assertEquals("O", ::topLevel.call("O"))
    assertEquals("O", ::topLevel.callBy(emptyMap()))

    val member = C::member
    assertEquals("O", member.callBy(mapOf(member.parameters.first() to C())))

    assertEquals("K", assertIs<String>(::returnsUnion.callBy(emptyMap())))

    assertEquals("O", runSuspend { ::suspendTopLevel.callSuspendBy(emptyMap()) })

    return "OK"
}
