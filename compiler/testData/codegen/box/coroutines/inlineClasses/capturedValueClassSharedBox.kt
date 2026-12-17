// WITH_STDLIB
// ISSUE: KT-92201

import kotlin.coroutines.*

inline value class V(val x: Int)

class Pump {
    var parked: Continuation<Unit>? = null
    var completions = 0
    var failure: Throwable? = null
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=testSuspendCapture count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=testSuspendCapture
fun testSuspendCapture(): String {
    val pump = Pump()
    var v = V(1)
    val sync = { v.x }
    if (sync() != 1) return "initial state: " + sync()
    val job: suspend () -> Unit = {
        v = V(7)
        suspendCoroutine<Unit> { pump.parked = it }
        v = V(19)
    }
    job.startCoroutine(object : Continuation<Unit> {
        override val context: CoroutineContext = EmptyCoroutineContext
        override fun resumeWith(result: Result<Unit>) {
            pump.completions++
            pump.failure = result.exceptionOrNull()
        }
    })
    pump.failure?.let { throw it }
    if (pump.parked == null) return "continuation was not parked"
    if (pump.completions != 0) return "premature completions: " + pump.completions
    if (v.x != 7) return "parked outer state: " + v.x
    if (sync() != 7) return "parked shared state: " + sync()
    pump.parked!!.resume(Unit)
    pump.failure?.let { throw it }
    if (pump.completions != 1) return "final completions: " + pump.completions
    if (v.x != 19) return "final outer state: " + v.x
    if (sync() != 19) return "final shared state: " + sync()
    return "OK"
}

fun box(): String = testSuspendCapture()
