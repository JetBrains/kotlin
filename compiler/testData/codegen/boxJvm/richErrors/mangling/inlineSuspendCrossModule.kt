// LANGUAGE: +RichErrors
// WITH_COROUTINES
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt

import helpers.*
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

error class Err

var continuation: () -> Unit = { }
var log = ""
var finished = false

suspend fun <T> foo(v: T): T = suspendCoroutineUninterceptedOrReturn { x ->
    continuation = {
        x.resume(v)
    }
    log += "foo($v);"
    COROUTINE_SUSPENDED
}

inline suspend fun bar(v: String | Err) {
    val s = if (v is String) v else "err"
    log += "before bar($s);"
    foo("1:$s")
    log += "inside bar($s);"
    foo("2:$s")
    log += "after bar($s);"
}

fun builder(c: suspend () -> Unit) {
    c.startCoroutine(handleResultContinuation {
        continuation = { }
        finished = true
    })
}

// MODULE: main(lib)
// FILE: main.kt

suspend fun baz() {
    bar("A")
    log += "between bar;"
    bar(Err())
}

// FILE: box.kt

import kotlin.test.assertEquals

val expectedString =
    "before bar(A);foo(1:A);@;inside bar(A);foo(2:A);@;after bar(A);" +
    "between bar;" +
    "before bar(err);foo(1:err);@;inside bar(err);foo(2:err);@;after bar(err);"

// Checked before `baz` is called, so that it is reported even if inlining `bar` produced invalid bytecode in `MainKt`.
fun checkForInlineTemplateName(): String? {
    val names = Class.forName("LibKt").declaredMethods.map { it.name }.toSet()
    val bar = names.singleOrNull { it.startsWith("bar") && "\$\$forInline" !in it }
        ?: return "FAIL: expected exactly one bar method without \$\$forInline, got $names"
    if ("$bar\$\$forInline" !in names) return "FAIL: no $bar\$\$forInline in $names"
    return null
}

fun box(): String {
    checkForInlineTemplateName()?.let { return it }

    builder {
        baz()
    }

    while (!finished) {
        log += "@;"
        continuation()
    }

    assertEquals(expectedString, log)

    return "OK"
}
