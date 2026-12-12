// TARGET_BACKEND: WASM
// ISSUE: KT-92119
// WITH_STDLIB

// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=loop inFunction=Generator.yieldValue count=0
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=loop inFunction="Generator$$yieldValueCOROUTINE$.doResume" count=1

import kotlin.coroutines.*

class Generator<T> {
    var generatorContinuation: Continuation<Unit>? = null
    var callerContinuation: Continuation<T>? = null

    suspend fun yieldValue(value: T) {
        suspendCoroutine<Unit> { continuation ->
            generatorContinuation = continuation
            callerContinuation?.resume(value)
        }
    }
}

private fun checkCase(hasCaller: Boolean): String {
    val generator = Generator<Int>()
    var callerResumes = 0
    var received: Int? = null
    var completed = 0
    var completionCalls = 0
    var failure: Throwable? = null

    if (hasCaller) {
        generator.callerContinuation = object : Continuation<Int> {
            override val context: CoroutineContext = EmptyCoroutineContext
            override fun resumeWith(result: Result<Int>) {
                callerResumes++
                result.fold({ received = it }, { failure = it })
            }
        }
    }

    val block: suspend () -> Unit = {
        generator.yieldValue(42)
        completed++
    }
    block.startCoroutine(object : Continuation<Unit> {
        override val context: CoroutineContext = EmptyCoroutineContext
        override fun resumeWith(result: Result<Unit>) {
            completionCalls++
            result.exceptionOrNull()?.let { failure = it }
        }
    })

    val expectedResumes = if (hasCaller) 1 else 0
    val expectedValue = if (hasCaller) 42 else null
    if (failure != null) return "Fail caller=$hasCaller: $failure"
    if (callerResumes != expectedResumes || received != expectedValue) {
        return "Fail caller=$hasCaller: resumes=$callerResumes, value=$received"
    }
    if (completed != 0 || completionCalls != 0) return "Fail caller=$hasCaller: did not suspend"

    val continuation = generator.generatorContinuation ?: return "Fail caller=$hasCaller: no continuation saved"
    continuation.resume(Unit)
    if (failure != null) return "Fail completion caller=$hasCaller: $failure"
    if (completed != 1 || completionCalls != 1 || callerResumes != expectedResumes) {
        return "Fail completion caller=$hasCaller: body=$completed, completion=$completionCalls, caller=$callerResumes"
    }
    return "OK"
}

fun box(): String {
    val result = checkCase(true)
    if (result != "OK") return result
    return checkCase(false)
}
