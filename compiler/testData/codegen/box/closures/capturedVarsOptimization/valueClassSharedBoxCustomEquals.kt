// LANGUAGE: +CustomEqualsInValueClasses
// ISSUE: KT-92201

// Custom equals declarations must not prevent primitive shared-box specialization.

inline value class Custom(val x: Int) {
    override fun equals(other: Any?): Boolean {
        return other is Custom && x % 10 == other.x % 10
    }
    override fun hashCode(): Int = x % 10
}

inline value class CustomOuter(val inner: Custom)

inline value class Typed(val x: Int) {
    operator fun equals(other: Typed): Boolean {
        return x % 10 == other.x % 10
    }
}

inline value class TypedOuter(val inner: Typed)

fun consume(block: () -> Unit) = block()

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureCustom count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureCustom
fun captureCustom(): String {
    var v = CustomOuter(Custom(1))
    consume { v = CustomOuter(Custom(11)) }
    val loaded = v.inner
    if (loaded.x != 11) return "custom payload: " + loaded.x
    return "OK"
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureTyped count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureTyped
fun captureTyped(): String {
    var v = TypedOuter(Typed(1))
    consume { v = TypedOuter(Typed(11)) }
    val loaded = v.inner
    if (loaded.x != 11) return "typed payload: " + loaded.x
    return "OK"
}

fun box(): String {
    captureCustom().let { if (it != "OK") return it }
    return captureTyped()
}
