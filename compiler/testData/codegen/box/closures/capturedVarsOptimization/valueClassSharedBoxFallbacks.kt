// ISSUE: KT-92201

inline value class V(val x: Int)
inline value class NullableField(val x: Int?)
inline value class Generic<T>(val x: T)

fun consume(block: () -> Unit) = block()

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureNullable count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureNullable
fun captureNullable(): String {
    var v: V? = null
    if (v != null) return "nullable initial: $v"
    consume { v = V(7) }
    if (v?.x != 7) return "nullable value: $v"
    consume { v = null }
    if (v != null) return "nullable final: $v"
    return "OK"
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureNullableField count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureNullableField
fun captureNullableField(): String {
    var v = NullableField(null)
    if (v.x != null) return "nullable field initial: " + v.x
    consume { v = NullableField(7) }
    if (v.x != 7) return "nullable field value: " + v.x
    consume { v = NullableField(null) }
    if (v.x != null) return "nullable field final: " + v.x
    return "OK"
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureErased count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureErased
fun captureErased(): String {
    var v = Generic(7)
    if (v.x != 7) return "erased before: " + v.x
    consume { v = Generic(19) }
    if (v.x != 19) return "erased after: " + v.x
    return "OK"
}

fun box(): String {
    captureNullable().let { if (it != "OK") return it }
    captureNullableField().let { if (it != "OK") return it }
    return captureErased()
}
