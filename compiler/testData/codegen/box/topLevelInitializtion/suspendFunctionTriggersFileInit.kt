// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-90564:
//     K/JS and K/Wasm backends before 2.5.20 do not run the file initializers from top-level suspend functions.
//     The test fails the same way when both stages are 2.5.0.
// ISSUE: KT-90564
// WITH_STDLIB
// WITH_COROUTINES

// FILE: another.kt

private val prop = run {
    log("prop")
}

fun regular() {
    log("regular")
}

suspend fun susp() {
    log("susp")
}

// FILE: util.kt

var l = ""
fun log(a: String) {
    l += a + ";"
}

// FILE: main.kt
import helpers.*
import kotlin.coroutines.*

fun box(): String {
    log("S")
    suspend { susp() }.startCoroutine(EmptyContinuation)
    regular()
    log("E")

    if (l != "S;prop;susp;regular;E;") return l
    return "OK"
}
