// WITH_STDLIB
// WITH_COROUTINES
// TARGET_BACKEND: NATIVE

import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

class Node

fun Node.wrap(): Node = this

class Holder(var value: String)

suspend fun suspendHere(): Node = suspendCoroutineUninterceptedOrReturn { continuation ->
    continuation.resume(Node())
    COROUTINE_SUSPENDED
}

fun builder(block: suspend () -> Unit) {
    block.startCoroutine(object : Continuation<Unit> {
        override val context: CoroutineContext = EmptyCoroutineContext
        override fun resumeWith(result: Result<Unit>) = result.getOrThrow()
    })
}

fun box(): String {
    val holder = Holder("")
    builder {
        holder.value = suspendHere()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap().wrap()
            .let { "OK" }
    }
    return holder.value
}
