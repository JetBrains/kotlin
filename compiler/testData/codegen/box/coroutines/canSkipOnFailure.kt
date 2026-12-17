// TARGET_BACKEND: JVM, NATIVE
// LANGUAGE: +JvmOptimizeImmediateRethrowForSuspend
// WITH_STDLIB
// WITH_COROUTINES
// WORKS_WHEN_VALUE_CLASS
import helpers.*
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

class TestException : RuntimeException()

var cont: Continuation<String>? = null

suspend fun suspendHere(): String = suspendCoroutineUninterceptedOrReturn { cont = it; COROUTINE_SUSPENDED }

OPTIONAL_JVM_INLINE_ANNOTATION
value class IC(val s: String)

suspend fun level3(): String = suspendHere() + "3"
suspend fun level2(): String = level3() + "2"
suspend fun icLevel(): IC = IC(level2())

val log = StringBuilder()

suspend fun withFinally(): String {
    try {
        return icLevel().s
    } finally {
        log.append("F")
    }
}

// The suspension point is in the catch block, so the try block does not protect it.
suspend fun suspendInCatch(): String =
    try {
        throw IllegalStateException()
    } catch (e: IllegalStateException) {
        level2() + "c"
    }

suspend fun suspendInCatchWithFinally(): String {
    try {
        try {
            throw IllegalStateException()
        } catch (e: IllegalStateException) {
            return level2()
        }
    } finally {
        log.append("G")
    }
}

open class A {
    open suspend fun f(): String = level2() + "A"
}

interface Runner {
    suspend fun run(): String
}

inline fun inlineBuilder(crossinline c: suspend () -> String): suspend () -> String = { c() + "i" }

inline fun inlineRunner(crossinline c: suspend () -> String): Runner = object : Runner {
    override suspend fun run(): String = c() + "o"
}

inline fun nestedBuilder(crossinline c: suspend () -> String): suspend () -> String = inlineBuilder { inlineRunner { c() }.run() }

fun run(block: suspend () -> String, resumeWith: Result<String>): Result<String> {
    var r: Result<String>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { r = it })
    val c = cont!!
    cont = null
    c.resumeWith(resumeWith)
    return r!!
}

fun check(name: String, block: suspend () -> String): String? {
    val success = run(block, Result.success("x"))
    if (success.isFailure) return "FAIL $name: unexpected failure ${success.exceptionOrNull()}"
    val ex = TestException()
    val failure = run(block, Result.failure(ex))
    if (failure.exceptionOrNull() !== ex) return "FAIL $name: $failure"
    return null
}

// Resumes the first `failAt` suspensions with success, the next one with failure, and the rest with success.
fun runAt(block: suspend () -> String, failAt: Int, ex: Throwable): Result<String> {
    var r: Result<String>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { r = it })
    repeat(failAt) {
        val c = cont!!
        cont = null
        c.resume("x")
    }
    val c = cont!!
    cont = null
    c.resumeWithException(ex)
    while (r == null) {
        val next = cont!!
        cont = null
        next.resume("x")
    }
    return r!!
}

// States: 0, 1, 2 outside of try, 3 inside of try, 4 outside of try, 5, 6, 7 inside of try.
suspend fun manyStates(): String {
    var s = level2() + level2()
    s += try {
        level2()
    } catch (e: TestException) {
        "c1"
    }
    s += level2()
    try {
        s += level2() + level2() + level2()
    } catch (e: TestException) {
        s += "c2"
    }
    return s
}

// Most resume points are outside of try, so canSkipOnFailure returns true by default and checks only state 4.
suspend fun mostlySkippable(): String {
    var s = level2() + level2() + level2()
    s += try {
        level2()
    } catch (e: TestException) {
        "c"
    }
    return s + level2() + level2()
}

// Most resume points are outside of try, so canSkipOnFailure returns true by default and checks states 5 and 6 in a lookupswitch.
suspend fun mostlySkippableWithFinally(): String {
    var s = level2() + level2() + level2() + level2()
    s += try {
        level2()
    } catch (e: TestException) {
        "c"
    }
    s += try {
        level2()
    } finally {
        log.append("F")
    }
    return s + level2() + level2()
}

fun checkManyStates(
    name: String,
    block: suspend () -> String,
    resumePoints: Int,
    caughtAt: Set<Int>,
    finallyFrom: Int = Int.MAX_VALUE,
): String? {
    for (failAt in 0 until resumePoints) {
        log.clear()
        val ex = TestException()
        val result = runAt(block, failAt, ex)
        if (failAt in caughtAt) {
            if (result.isFailure) return "FAIL $name $failAt: not caught $result"
        } else {
            if (result.exceptionOrNull() !== ex) return "FAIL $name $failAt: $result"
        }
        val expectedLog = if (failAt >= finallyFrom) "F" else ""
        if (log.toString() != expectedLog) return "FAIL $name $failAt: log is '$log'"
    }
    return null
}

fun box(): String {
    check("named") { level2() }?.let { return it }
    check("inline class") { icLevel().s }?.let { return it }
    check("crossinline lambda", inlineBuilder { level2() })?.let { return it }
    check("crossinline object") { inlineRunner { level2() }.run() }?.let { return it }
    check("nested crossinline", nestedBuilder { level2() })?.let { return it }
    check("open") { A().f() }?.let { return it }
    check("finally") { withFinally() }?.let { return it }
    if (log.toString() != "FF") return "FAIL finally: $log"
    check("catch") { suspendInCatch() }?.let { return it }
    check("catch with finally") { suspendInCatchWithFinally() }?.let { return it }
    if (log.toString() != "FFGG") return "FAIL catch with finally: $log"

    checkManyStates("named", { manyStates() }, 7, setOf(2, 4, 5, 6))?.let { return it }
    checkManyStates("lambda", {
        var s = level2() + level2()
        s += try {
            level2()
        } catch (e: TestException) {
            "c1"
        }
        s += level2()
        try {
            s += level2() + level2() + level2()
        } catch (e: TestException) {
            s += "c2"
        }
        s
    }, 7, setOf(2, 4, 5, 6))?.let { return it }

    checkManyStates("mostly skippable", { mostlySkippable() }, 6, setOf(3))?.let { return it }
    checkManyStates("mostly skippable lambda", {
        var s = level2() + level2() + level2()
        s += try {
            level2()
        } catch (e: TestException) {
            "c"
        }
        s + level2() + level2()
    }, 6, setOf(3))?.let { return it }
    checkManyStates("mostly skippable with finally", { mostlySkippableWithFinally() }, 8, setOf(4), finallyFrom = 4)?.let { return it }
    checkManyStates("mostly skippable with finally lambda", {
        var s = level2() + level2() + level2() + level2()
        s += try {
            level2()
        } catch (e: TestException) {
            "c"
        }
        s += try {
            level2()
        } finally {
            log.append("F")
        }
        s + level2() + level2()
    }, 8, setOf(4), finallyFrom = 4)?.let { return it }

    val ex = TestException()
    val caught = run({
        try {
            level2()
        } catch (e: TestException) {
            if (e === ex) "caught" else "wrong exception"
        }
    }, Result.failure(ex))
    if (caught.getOrNull() != "caught") return "FAIL catch: $caught"

    // Resume with failure in state 0 of a lambda.
    val ex0 = TestException()
    var r0: Result<String>? = null
    val lambda: suspend () -> String = { level2() }
    lambda.createCoroutine(Continuation(EmptyCoroutineContext) { r0 = it }).resumeWithException(ex0)
    if (r0?.exceptionOrNull() !== ex0) return "FAIL state 0: $r0"

    return "OK"
}
