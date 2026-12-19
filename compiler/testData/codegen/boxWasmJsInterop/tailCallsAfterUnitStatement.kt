// TARGET_BACKEND: WASM
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4
// ^ `-Xwasm-enable-tail-calls` was introduced in 2.5

// A statement followed by `return Unit` to a tail return target is a tail statement.
// Non-regular compilation modes (e.g. single-module) disable cross-file optimisations, so there `Unit` stays a call to
// its instance getter instead of a field read; the tail statement rule must recognize both shapes.

// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=unitStmtThenReturn
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=viaUnitInlineWithReturn
// Only `otherUnit()` is a tail call here, `unitCallee()` must be executed before it.
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=unitStmtThenReturnCall count=1

var counter = 0

fun unitCallee() { counter++ }
fun otherUnit() { counter += 10 }

inline fun unitInlineWithReturn() {
    unitCallee()
    return
}

fun unitStmtThenReturn() {
    unitCallee()
    return
}

fun viaUnitInlineWithReturn() = unitInlineWithReturn()

fun unitStmtThenReturnCall() {
    unitCallee()
    return otherUnit()
}

fun box(): String {
    unitStmtThenReturn()
    if (counter != 1) return "FAIL unitStmtThenReturn: $counter"
    viaUnitInlineWithReturn()
    if (counter != 2) return "FAIL viaUnitInlineWithReturn: $counter"
    counter = 0
    unitStmtThenReturnCall()
    if (counter != 11) return "FAIL unitStmtThenReturnCall: $counter"
    return "OK"
}
