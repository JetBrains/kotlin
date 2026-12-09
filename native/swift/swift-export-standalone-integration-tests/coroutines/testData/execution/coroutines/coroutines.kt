// KIND: STANDALONE
// MODULE: Main
// FILE: coroutines.kt

import kotlinx.coroutines.*

object Foo

fun testPrimitiveProducedLambda(): suspend ()->Int = ::testPrimitive

suspend fun testPrimitive(): Int {
    delay(33L)
    return 42
}

suspend fun testAny(): Any {
    delay(33L)
    return Foo
}

suspend fun testObject(): Foo {
    delay(33L)
    return Foo
}

suspend fun testCustom(): String {
    delay(33L)
    return "Hello, World!"
}

suspend fun callAfter(delay: Long, callback: () -> Int): Int {
    delay(delay)
    return callback()
}

suspend fun cancelAfter(delay: Long): Int {
    delay(delay)
    val reason = CancellationException("Cancelled after $delay")
    currentCoroutineContext().cancel(reason)
    throw reason
}

suspend fun cancelSilentlyAfter(delay: Long, callback: () -> Int): Int {
    delay(delay)
    currentCoroutineContext().cancel()
    return callback()
}

suspend fun cancelAfterAndSuspend(delay: Long): Long {
    delay(delay)
    val reason = CancellationException("Cancelled after $delay")
    currentCoroutineContext().cancel(reason)
    delay(10_000)
    return delay
}

suspend fun cancelImmediately(): Int {
    val reason = CancellationException("Cancelled")
    currentCoroutineContext().cancel(reason)
    throw reason
}

suspend fun throwAfter(delay: Long, message: String): Int {
    delay(delay)
    error(message)
}

suspend fun throwImmediately(message: String): Int {
    error(message)
}

suspend fun throwNothingAfter(delay: Long, message: String): Nothing {
    delay(delay)
    error(message)
}

suspend fun throwNothingImmediately(message: String): Nothing {
    error(message)
}

suspend fun throwNonException(message: String): Int {
    class NonExceptionThrowable(message: String) : Throwable(message)
    throw NonExceptionThrowable(message)
}

suspend fun neverCompletes(): Int = coroutineScope {
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {}
    }
}

suspend fun finallyDelayInt(delay: Long, onFinally: (() -> Unit)?): Int {
    var result = 0
    try {
        delay(delay)
        return 67
    } finally {
        onFinally?.invoke()
    }
    return result
}

suspend fun testOnAnotherThread(): Int = withContext(Dispatchers.Default) {
    delay(10L)
    42
}

suspend fun throwInFinally(message: String): Int {
    try {
        delay(10L)
        return 42
    } finally {
        error(message)
    }
}

suspend fun cancelledWithThrowInFinally(delay: Long, message: String): Int {
    try {
        delay(delay)
        return 42
    } finally {
        error(message)
    }
}

suspend fun timeout(timeMillis: Long): Long = withTimeout(timeMillis) {
    delay(timeMillis * 1_000)
    timeMillis
}
