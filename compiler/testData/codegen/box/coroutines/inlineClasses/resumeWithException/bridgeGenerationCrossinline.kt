// WITH_STDLIB
// WITH_COROUTINES
// FILE: lib.kt
import kotlin.coroutines.*

@Suppress("UNSUPPORTED_FEATURE")
inline value class Result<T>(val a: Any?) {
    fun getOrThrow(): T = a as T
}

abstract class ResultReceiver<T> {
    abstract suspend fun receive(result: Result<T>)
}

inline fun <T> ResultReceiver(crossinline f: (Result<T>) -> Unit): ResultReceiver<T> =
    object : ResultReceiver<T>() {
        override suspend fun receive(result: Result<T>) {
            f(result)
        }
    }

// FILE: main.kt
import helpers.*
import kotlin.coroutines.*

var result = "FAIL"

fun builder(c: suspend () -> Unit) {
    c.startCoroutine(handleExceptionContinuation {
        result = it.message!!
    })
}

var c: Continuation<Any>? = null

suspend fun <T> suspendMe(): T = suspendCoroutine {
    @Suppress("UNCHECKED_CAST")
    c = it as Continuation<Any>
}

fun test() {
    var invoked = false
    val receiver = ResultReceiver<String> { result ->
        invoked = true
        result.getOrThrow()
    }

    builder  {
        receiver.receive(Result(suspendMe()))
    }
    c?.resumeWithException(IllegalStateException("OK"))
    if (invoked) {
        throw RuntimeException("Fail")
    }
}

fun box(): String {
    test()
    return result
}
