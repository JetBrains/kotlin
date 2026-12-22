// WITH_STDLIB
// LANGUAGE: +NoWhenBranchMatchedExceptionWithMessage
// ISSUE: KT-92461
// IGNORE_BACKEND: JVM, JS_IR, JS_IR_ES6
// ^ KT-92461: throws NullPointerException on JVM and TypeError on JS
// WASM_IGNORE_FOR: mode=single-module
// ^ `get()` returns a non-null value in this mode
// DONT_TARGET_EXACT_BACKEND: NATIVE
// ^Native fails on Linux with ld.lld: error: duplicate symbol
// MODULE: m1
// FILE: m1.kt
sealed interface S
class K : S

fun get(): S = K()

// MODULE: m12
// FILE: m1.kt
sealed interface S
class K : S

fun get(): S? = null

// MODULE: m2(m1)
// FILE: m2.kt
fun test(): String {
    return when (get()) {
        is K -> ""
    }
}

// MODULE: m3(m12, m2)
// FILE: box.kt
fun box(): String {
    try {
        test()
    } catch (e: Exception) {
        val m = e.message
        if (m != "No branch matched for subject: null") return "wrong message: $m"
        return "OK"
    }
    return "exception was expected"
}
