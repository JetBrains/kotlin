// LANGUAGE: +RichErrors
// WITH_STDLIB

import kotlin.coroutines.*

fun <T> runBlocking(c: suspend () -> T): T {
    var res: T? = null
    c.startCoroutine(Continuation(EmptyCoroutineContext) {
        res = it.getOrThrow()
    })
    return res!!
}

suspend fun g() {}

suspend fun f(x: List<Int | RichError>?): String {
    g()
    return "O"
}

class C<T : Any? | RichError> {
    suspend fun f(): String {
        g()
        return "K"
    }
}

fun box() = runBlocking { f(null) + C<Int>().f() }
