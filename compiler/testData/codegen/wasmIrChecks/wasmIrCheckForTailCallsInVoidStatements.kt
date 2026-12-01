// TARGET_BACKEND: WASM
// ENABLE_TAIL_CALLS
// WITH_STDLIB
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4
// ^ `-Xwasm-enable-tail-calls` was introduced in 2.5

// In a Unit-returning function, a call to another Unit-returning function is a tail call even when its value is
// discarded: `UnitToVoidLowering` wraps such calls into `consumeAnyIntoVoid(...)`, and inlined lambdas may be wrapped
// into `IMPLICIT_COERCION_TO_UNIT`. Both only drop the value, so the call stays in tail position.

// `if` / `when` used as the last statement: branch results become `consumeAnyIntoVoid(call)`
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=ifElseStatement count=2
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=ifWithoutElseStatement count=1
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=whenStatement count=3
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=ifElseBlocksStatement count=2

// Inlined lambda whose result is coerced to Unit: `run { g() }`
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=runLambdaStatement

// The same `if` used as a return value is already handled
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=ifElseExpressionBody count=2

// A discarded call to a function returning a value can't be a tail call of a Unit-returning function
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=ifNonUnitCalleeStatement

// A call followed by other code in the branch is not a tail call
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=ifCallThenSideEffect

var counter = 0

fun g() { counter += 1 }
fun h() { counter += 100 }
fun intCallee(): Int { counter += 1000; return counter }

fun ifElseStatement(c: Boolean) {
    if (c) g() else h()
}

fun ifWithoutElseStatement(c: Boolean) {
    if (c) g()
}

fun whenStatement(x: Int) {
    when (x) {
        1 -> g()
        2 -> h()
        else -> g()
    }
}

fun ifElseBlocksStatement(c: Boolean) {
    if (c) {
        counter += 10
        g()
    } else {
        counter -= 10
        h()
    }
}

fun runLambdaStatement() {
    run { g() }
}

fun ifElseExpressionBody(c: Boolean) = if (c) g() else h()

fun ifNonUnitCalleeStatement(c: Boolean) {
    if (c) intCallee()
}

fun ifCallThenSideEffect(c: Boolean) {
    if (c) {
        g()
        counter += 10
    }
}

fun box(): String {
    counter = 0
    ifElseStatement(true)
    ifElseStatement(false)
    if (counter != 101) return "FAIL ifElseStatement: $counter"

    counter = 0
    ifWithoutElseStatement(true)
    ifWithoutElseStatement(false)
    if (counter != 1) return "FAIL ifWithoutElseStatement: $counter"

    counter = 0
    whenStatement(1)
    whenStatement(2)
    whenStatement(3)
    if (counter != 102) return "FAIL whenStatement: $counter"

    counter = 0
    ifElseBlocksStatement(true)
    ifElseBlocksStatement(false)
    if (counter != 101) return "FAIL ifElseBlocksStatement: $counter"

    counter = 0
    runLambdaStatement()
    if (counter != 1) return "FAIL runLambdaStatement: $counter"

    counter = 0
    ifElseExpressionBody(true)
    ifElseExpressionBody(false)
    if (counter != 101) return "FAIL ifElseExpressionBody: $counter"

    counter = 0
    ifNonUnitCalleeStatement(true)
    if (counter != 1000) return "FAIL ifNonUnitCalleeStatement: $counter"

    counter = 0
    ifCallThenSideEffect(true)
    if (counter != 11) return "FAIL ifCallThenSideEffect: $counter"

    return "OK"
}
