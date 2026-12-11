// WITH_STDLIB
// TARGET_BACKEND: JVM
// NO_CHECK_LAMBDA_INLINING

// MODULE: lib
// FILE: lib.kt

import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

suspend inline fun <reified T> fooInlineReified(value: T): T {
    var x: Any? = "fail"
    suspendCoroutineUninterceptedOrReturn<Unit> {
        x = value
        it.resume(Unit)
        COROUTINE_SUSPENDED
    }
    return x as T
}

// MODULE: main(lib)
// FILE: main.kt

import kotlin.coroutines.*

fun box(): String {
    var result = ""
    suspend {
        result = fooInlineReified("O") + fooInlineReified("K")
    }.startCoroutine(Continuation(EmptyCoroutineContext) { it.getOrThrow() })
    return result
}
