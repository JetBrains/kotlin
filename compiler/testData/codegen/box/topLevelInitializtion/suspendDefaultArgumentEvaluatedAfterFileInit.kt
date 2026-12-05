// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-90564:
//     K/JS and K/Wasm backends before 2.5.20 do not run the file initializers from top-level suspend functions.
//     The test fails the same way when both stages are 2.5.0.
// WITH_STDLIB
// WITH_COROUTINES
// FILE: another.kt

private val prop = run {
    log("prop")
}

suspend fun foo(unused: Unit = boo()) {
    log("foo")
}

// FILE: util.kt

var l = ""
fun log(a: String) {
    l += a + ";"
}

fun boo() {
    log("boo")
}

// FILE: main.kt
import helpers.*
import kotlin.coroutines.*

fun box(): String {
    log("S")
    suspend { foo() }.startCoroutine(EmptyContinuation)
    log("E")

    if (l != "S;prop;boo;foo;E;") return l
    return "OK"
}
