// ISSUE: KT-92201

inline value class V(val x: Int)

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureReference count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureReference
fun captureReference(): () -> String {
    var v = V(1)
    fun step(): V {
        val old = v
        v = V(v.x + 1)
        return old
    }
    val direct = step().x
    val directState = v.x
    v = V(1)
    val ref = ::step
    return fun(): String {
        if (direct != 1) return "direct result: $direct"
        if (directState != 2) return "direct state: $directState"
        val first = ref().x
        if (first != 1) return "reference first: $first"
        val second = ref().x
        if (second != 2) return "reference second: $second"
        if (v.x != 3) return "reference final: " + v.x
        return "OK"
    }
}

fun box(): String = captureReference()()
