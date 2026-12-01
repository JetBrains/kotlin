// TARGET_BACKEND: WASM
// ENABLE_TAIL_CALLS
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4
// ^ `-Xwasm-enable-tail-calls` was introduced in 2.5

// A `return@L` to a returnable block which is itself in tail position is a tail position too.
// Inlined function bodies are returnable blocks.

// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=viaInline
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=viaInlineWithReturn count=2
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=viaNestedInline

// In a Unit-returning function, a statement followed by `return Unit` to a tail return target is a tail statement.
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=unitStmtThenReturn
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=viaUnitInlineWithReturn

// Calls which are not in tail position must stay plain calls.
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=notTailAlso
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=notTailAfter
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=notTailInTry
// Only `otherUnit()` is a tail call here, `unitCallee()` must be executed before it.
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=unitStmtThenReturnCall count=1

class Node(val next: Node?, val value: Int)

var counter = 0

fun Node.callee(): Node? = next
fun Node.other(): Node? = this

fun unitCallee() { counter++ }
fun otherUnit() { counter += 10 }

inline fun inl(n: Node): Node? = n.callee()

inline fun inlWithReturn(n: Node): Node? {
    if (n.value == 0) return n.other()
    return n.callee()
}

inline fun outerInl(n: Node): Node? = inl(n)

inline fun unitInlineWithReturn() {
    unitCallee()
    return
}

fun viaInline(n: Node): Node? = inl(n)

fun viaInlineWithReturn(n: Node): Node? = inlWithReturn(n)

fun viaNestedInline(n: Node): Node? = outerInl(n)

fun unitStmtThenReturn() {
    unitCallee()
    return
}

fun viaUnitInlineWithReturn() = unitInlineWithReturn()

fun notTailAlso(n: Node): Node? = inl(n).also { counter++ }

fun notTailAfter(n: Node): Node? {
    val r = inl(n)
    counter++
    return r
}

fun notTailInTry(n: Node): Node? = try {
    inl(n)
} catch (e: Throwable) {
    null
}

fun unitStmtThenReturnCall() {
    unitCallee()
    return otherUnit()
}

fun box(): String {
    val last = Node(null, 0)
    val n = Node(last, 1)

    if (viaInline(n) !== last) return "FAIL viaInline"
    if (viaInlineWithReturn(n) !== last) return "FAIL viaInlineWithReturn 1"
    if (viaInlineWithReturn(last) !== last) return "FAIL viaInlineWithReturn 2"
    if (viaNestedInline(n) !== last) return "FAIL viaNestedInline"

    counter = 0
    unitStmtThenReturn()
    if (counter != 1) return "FAIL unitStmtThenReturn: $counter"
    viaUnitInlineWithReturn()
    if (counter != 2) return "FAIL viaUnitInlineWithReturn: $counter"

    counter = 0
    if (notTailAlso(n) !== last || counter != 1) return "FAIL notTailAlso: $counter"
    if (notTailAfter(n) !== last || counter != 2) return "FAIL notTailAfter: $counter"
    if (notTailInTry(n) !== last) return "FAIL notTailInTry"

    counter = 0
    unitStmtThenReturnCall()
    if (counter != 11) return "FAIL unitStmtThenReturnCall: $counter"

    return "OK"
}
