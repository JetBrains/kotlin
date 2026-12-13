// TARGET_BACKEND: WASM
// ISSUE: KT-91749
// WITH_STDLIB
// WITH_COROUTINES
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=suspendDefaults$default
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=struct.new inFunction=suspendDefaults$default
// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt inFunction=nullablePrimitive$default

import helpers.*
import kotlin.coroutines.*

var continuation: Continuation<Unit>? = null

suspend fun suspendDefaults(x: Int = 41, y: Int = x + 1): Int {
    suspendCoroutine<Unit> { continuation = it }
    return x + y
}

suspend fun nullablePrimitive(x: Int? = 5): Int? = x

fun box(): String {
    var result = "FAIL not completed"
    val test: suspend () -> String = {
        when {
            suspendDefaults() != 83 -> "FAIL omitted"
            suspendDefaults(0) != 1 -> "FAIL dependent default"
            suspendDefaults(y = 0) != 41 -> "FAIL named argument"
            suspendDefaults(0, 0) != 0 -> "FAIL explicit zero"
            nullablePrimitive() != 5 || nullablePrimitive(null) != null || nullablePrimitive(0) != 0 -> "FAIL nullable control"
            else -> "OK"
        }
    }
    test.startCoroutine(handleResultContinuation { result = it })
    var resumptions = 0
    while (continuation != null) {
        val next = continuation!!
        continuation = null
        if (++resumptions > 4) return "FAIL too many suspensions"
        next.resume(Unit)
    }
    if (result != "OK") return result
    return if (resumptions == 4) "OK" else "FAIL suspension count: $resumptions"
}
