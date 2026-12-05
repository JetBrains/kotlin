// LANGUAGE: +RichErrors
// WITH_STDLIB

@file:JvmName("Facade")

import kotlin.coroutines.*
import kotlin.test.assertEquals

error class Err

fun topLevel(x: String | Err = "O"): String = if (x is String) x else "FAIL"

// Not invoked here: it is enough that `checkDefaultStubNames` sees its `$default` stub; invoking
// it via kotlin-reflect is covered by defaultArgumentsReflection.kt.
fun returnsUnion(x: String = "K"): String | Err = x

suspend fun suspendTopLevel(x: String | Err = "O"): String = if (x is String) x else "FAIL"

suspend fun <T> genericSuspend(t: T, x: String | Err = "O"): String = if (x is String) x else "FAIL"

class C {
    fun member(x: String | Err = "O"): String = if (x is String) x else "FAIL"

    suspend fun suspendMember(x: String | Err = "O"): String = if (x is String) x else "FAIL"
}

fun checkDefaultStubNames(klass: Class<*>): String? {
    val names = klass.declaredMethods.map { it.name }.toSet()
    for (name in names) {
        if (name.endsWith("\$default") && name.removeSuffix("\$default") !in names) {
            return "FAIL: $name in ${klass.name} has no matching method, got $names"
        }
    }
    return null
}

fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

fun box(): String {
    checkDefaultStubNames(Class.forName("Facade"))?.let { return it }
    checkDefaultStubNames(C::class.java)?.let { return it }

    assertEquals("O", topLevel())
    assertEquals("O", C().member())
    assertEquals("O", runSuspend { suspendTopLevel() })
    assertEquals("O", runSuspend { C().suspendMember() })
    assertEquals("O", runSuspend { genericSuspend(1) })

    return "OK"
}
