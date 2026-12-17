// ISSUE: KT-92876
// WITH_STDLIB

import kotlin.coroutines.*

// `continue` in a do-while loop must evaluate the loop condition, not jump to the start of the loop body.

var log = ""

suspend fun suspendCall() {}

suspend fun <T> id(value: T): T = value

fun guard(i: Int) {
    if (i > 10) error("infinite loop")
}

fun condition(i: Int): Boolean = if (i == 0) true else error("in condition")

suspend fun plainContinue() {
    var i = 0
    do {
        i++
        guard(i)
        if (i == 3) continue
        suspendCall()
        log += i
    } while (i < 3)
}

suspend fun suspendCallInCondition() {
    var i = 0
    do {
        i++
        guard(i)
        if (i % 2 == 0) continue
        log += i
    } while (id(i) < 4)
}

// The condition throws after `continue` jumps out of the try: the inner catch must not catch it.
suspend fun continueFromTryToThrowingCondition() {
    var i = 0
    var iterations = 0
    do {
        guard(++iterations)
        try {
            suspendCall()
            continue
        } catch (e: IllegalStateException) {
            log += "inner;"
            throw e
        }
    } while (condition(i++))
}

suspend fun labeledContinueFromInnerLoop() {
    var i = 0
    outer@ do {
        i++
        guard(i)
        log += "$i;"
        while (true) {
            suspendCall()
            continue@outer
        }
    } while (i < 2)
}

var failures = ""

fun check(name: String, expected: String, test: suspend () -> Unit) {
    log = ""
    var completed = false
    test.startCoroutine(Continuation(EmptyCoroutineContext) {
        completed = true
        it.exceptionOrNull()?.let { e -> log += "exception: ${e.message}" }
    })
    when {
        !completed -> failures += "$name: not completed (log=$log); "
        log != expected -> failures += "$name: $log; "
    }
}

fun box(): String {
    check("plainContinue", "12", ::plainContinue)
    check("suspendCallInCondition", "13", ::suspendCallInCondition)
    check("continueFromTryToThrowingCondition", "exception: in condition", ::continueFromTryToThrowingCondition)
    check("labeledContinueFromInnerLoop", "1;2;", ::labeledContinueFromInnerLoop)
    return if (failures.isEmpty()) "OK" else "FAIL: $failures"
}
