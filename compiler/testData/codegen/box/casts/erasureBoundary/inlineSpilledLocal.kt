// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// FREE_COMPILER_ARGS: -Xbinary=genericSafeCasts=true
// WITH_STDLIB
// A local of an inline function which is live across a suspension point in the inlined lambda is spilled into the
// continuation, so it is read from a field.
@file:Suppress("UNCHECKED_CAST")
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

fun runSuspend(block: suspend () -> Any?): String {
    var r = "FAIL: not completed"
    block.startCoroutine(Continuation(EmptyCoroutineContext) {
        r = when (val e = it.exceptionOrNull()) { null -> "FAIL: no exception"; is ClassCastException -> "OK"; else -> "FAIL: $e" }
    })
    return r
}

class Data(val x: Int)

fun expectCCE(block: () -> Any?): String =
    try { block(); "FAIL: no exception" } catch (e: ClassCastException) { "OK" } catch (e: Throwable) { "FAIL: $e" }

suspend fun suspendHere(): Unit = suspendCoroutineUninterceptedOrReturn { c -> c.resume(Unit); COROUTINE_SUSPENDED }

inline fun <T> List<T>.withFirst(b: (T) -> Unit): T { val f = this[0]; b(f); return f }

fun box() = runSuspend { var s = 0; (listOf<Any>("str") as List<Data>).withFirst { suspendHere(); s += it.x }; s }
