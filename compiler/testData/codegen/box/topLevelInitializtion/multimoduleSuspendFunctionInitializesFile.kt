// ISSUE: KT-90564
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.4,2.5
// KT-90564: Fixed in 2.5.20-Beta1
// WITH_STDLIB
// WITH_COROUTINES

// DONT_TARGET_EXACT_BACKEND: NATIVE, JS_IR, JS_IR_ES6
// SKIP_IR_DESERIALIZATION_CHECKS
// ISSUE: KT-91417
// ^^^ Due to the changes in IR linking and due to coroutine helpers that are added to each module by `WITH_COROUTINES` directive,
//     there is a cyclic dependency between modules `state` and `lib`. Thus, test fails.

// MODULE: state
// FILE: state.kt
var log = ""
var initializationCount = 0

// MODULE: lib(state)
// FILE: target.kt
private val marker = run {
    initializationCount++
    log += "init;"
}

suspend fun target() {
    log += "body;"
}

// MODULE: main(state, lib)
// FILE: main.kt
import kotlin.coroutines.*

fun box(): String {
    if (initializationCount != 0) return "initialized before call"
    var completions = 0
    val completion = Continuation<Unit>(EmptyCoroutineContext) {
        it.getOrThrow()
        completions++
    }
    val action: suspend () -> Unit = { target() }
    action.startCoroutine(completion)
    action.startCoroutine(completion)
    if (log != "init;body;body;") return log
    if (initializationCount != 1 || completions != 2) return "invalid counts"
    return "OK"
}
