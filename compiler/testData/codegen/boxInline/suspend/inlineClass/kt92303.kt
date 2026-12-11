// WITH_STDLIB
// NO_CHECK_LAMBDA_INLINING
// MODULE: lib
// FILE: lib.kt

import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

var continuation: Continuation<Unit>? = null

suspend fun suspendHere() {
    suspendCoroutineUninterceptedOrReturn<Unit> {
        continuation = it
        COROUTINE_SUSPENDED
    }
}

inline value class IC(val value: Any?)

suspend fun <T> result(value: T): Result<T> {
    suspendHere()
    return Result.success(value)
}

suspend fun ic(value: Any?): IC {
    suspendHere()
    return IC(value)
}

suspend inline fun <reified T> inlineResult(value: T): Result<T> = result(value)

suspend inline fun <reified T> inlineIC(value: T): IC = ic(value)

// MODULE: main(lib)
// FILE: main.kt

import kotlin.coroutines.*

fun box(): String {
    var result = "Fail"
    suspend {
        result = inlineResult("O").getOrThrow() + inlineIC("K").value
    }.startCoroutine(Continuation(EmptyCoroutineContext) { it.getOrThrow() })

    while (true) {
        val c = continuation ?: break
        continuation = null
        c.resume(Unit)
    }

    return result
}
