// ISSUE: KT-91167
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the expectations changed with the fix of KT-90564:
//     K/JS and K/Wasm backends before 2.5.20 do not run the file initializers from top-level suspend functions.
//     The fix of KT-91167 for K/Wasm is in 2.5.0 too, but the test also expects the file initializers to run
//     from the referenced suspend function.
//     The test fails the same way when both stages are 2.5.0.
// WITH_STDLIB
// WITH_COROUTINES
// FILE: log.kt

var l = ""
fun log(a: String) {
    l += a + ";"
}

// FILE: main.kt
import helpers.*
import kotlin.coroutines.*

fun box(): String {
    log("S")
    val t = Foo()
    log("M")
    t.reference.startCoroutine(EmptyContinuation)
    log("E")

    if (l != "S;Foo init;M;target prop;target;E;") return l
    return "OK"
}

// FILE: another.kt

private val prop = run {
    log("top-level prop")
}

class Foo {
    init {
        log("Foo init")
    }
    val reference: suspend () -> Unit = ::target
}

// FILE: target.kt

private val targetProp = run {
    log("target prop")
}

suspend fun target() {
    log("target")
}
