// LANGUAGE: +FullValueClasses
// ISSUE: KT-92201

value class Full(val x: Int)
inline value class Inline(val x: Int)

fun consume(block: () -> Unit) = block()

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureFullMutable count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureFullMutable
fun captureFullMutable(): String {
    var v = Full(1)
    if (v.x != 1) return "full before: " + v.x
    consume { v = Full(7) }
    if (v.x != 7) return "full after: " + v.x
    return "OK"
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureInlineMutable count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureInlineMutable
fun captureInlineMutable(): String {
    var v = Inline(1)
    if (v.x != 1) return "inline before: " + v.x
    consume { v = Inline(7) }
    if (v.x != 7) return "inline after: " + v.x
    return "OK"
}

fun box(): String {
    captureFullMutable().let { if (it != "OK") return it }
    return captureInlineMutable()
}
