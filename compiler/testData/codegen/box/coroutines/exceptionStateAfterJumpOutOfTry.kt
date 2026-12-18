// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// KT-92621: Fixed in 2.5.20-Beta2
// ISSUE: KT-92621
// WITH_STDLIB
// WITH_COROUTINES

import helpers.*
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

var log = ""

suspend fun suspendCall() {}

suspend fun throwingSuspendCall(): Unit = suspendCoroutineUninterceptedOrReturn { c ->
    c.resumeWithException(IllegalStateException("from call"))
    COROUTINE_SUSPENDED
}

inline fun <T> inlineTry(block: () -> T): T {
    try {
        return block()
    } catch (e: IllegalStateException) {
        log += "inline catch;"
        throw e
    }
}

suspend fun breakFromTry() {
    try {
        while (true) {
            try {
                suspendCall()
                break
            } catch (e: IllegalStateException) {
                log += "inner;"
                break
            }
        }
        error("after")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend fun breakFromNestedTries() {
    try {
        while (true) {
            try {
                try {
                    suspendCall()
                    break
                } catch (e: IllegalStateException) {
                    log += "inner1;"
                    throw e
                }
            } catch (e: IllegalStateException) {
                log += "inner2;"
                throw e
            }
        }
        error("after")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend fun breakToInnerLoopWithTryBetweenLoops() {
    try {
        while (true) {
            try {
                while (true) {
                    try {
                        suspendCall()
                        break
                    } catch (e: IllegalStateException) {
                        log += "inner;"
                        throw e
                    }
                }
                error("after")
            } catch (e: IllegalStateException) {
                log += "mid;"
                throw e
            }
        }
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend fun labeledBreakAcrossTryBetweenLoops() {
    try {
        outer@ while (true) {
            try {
                while (true) {
                    try {
                        suspendCall()
                        break@outer
                    } catch (e: IllegalStateException) {
                        log += "inner;"
                        throw e
                    }
                }
            } catch (e: IllegalStateException) {
                log += "mid;"
                throw e
            }
        }
        error("after")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend fun returnFromInlinedTry() {
    try {
        inlineTry { suspendCall() }
        error("after")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend inline fun nonLocalReturnThroughInlinedTryHelper(): Int {
    inlineTry<Unit> {
        suspendCall()
        return 1
    }
    return 2
}

suspend fun nonLocalReturnThroughInlinedTry() {
    try {
        val value = nonLocalReturnThroughInlinedTryHelper()
        error("after $value")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

// The suspend call itself throws: the exception must still reach the inner catch first.
suspend fun throwInCallBeforeBreak() {
    try {
        while (true) {
            try {
                throwingSuspendCall()
                break
            } catch (e: IllegalStateException) {
                log += "inner;"
                throw e
            }
        }
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

suspend fun throwInCallThenBreakFromCatch() {
    try {
        while (true) {
            try {
                throwingSuspendCall()
                break
            } catch (e: IllegalStateException) {
                log += "inner;"
                break
            }
        }
        error("after")
    } catch (e: IllegalStateException) {
        log += "outer;"
    }
}

var failures = ""

fun check(name: String, expected: String, test: suspend () -> Unit) {
    log = ""
    var failure: Throwable? = null
    test.startCoroutine(Continuation(EmptyCoroutineContext) { failure = it.exceptionOrNull() })
    when {
        failure != null -> failures += "$name: unexpected $failure; "
        log != expected -> failures += "$name: $log; "
    }
}

fun box(): String {
    check("breakFromTry", "outer;", ::breakFromTry)
    check("breakFromNestedTries", "outer;", ::breakFromNestedTries)
    check("breakToInnerLoopWithTryBetweenLoops", "mid;outer;", ::breakToInnerLoopWithTryBetweenLoops)
    check("labeledBreakAcrossTryBetweenLoops", "outer;", ::labeledBreakAcrossTryBetweenLoops)
    check("returnFromInlinedTry", "outer;", ::returnFromInlinedTry)
    check("nonLocalReturnThroughInlinedTry", "outer;", ::nonLocalReturnThroughInlinedTry)
    check("throwInCallBeforeBreak", "inner;outer;", ::throwInCallBeforeBreak)
    check("throwInCallThenBreakFromCatch", "inner;outer;", ::throwInCallThenBreakFromCatch)
    return if (failures.isEmpty()) "OK" else "FAIL: $failures"
}
