// ISSUE: KT-92201

inline value class V(val x: Int)

interface State<T> {
    fun read(): T
    fun write(value: T)
    fun peek(): T = read()
}

// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled="kotlin.internal.SharedVariableBoxInt.<init>" inFunction=captureMembers count=1
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled="kotlin.internal.SharedVariableBox.<init>" inFunction=captureMembers
fun captureMembers(): () -> String {
    var v = V(1)
    class Named : State<V> {
        override fun read(): V = v
        override fun write(value: V) { v = value }
    }
    val named = Named()
    val anonymous = object : State<V> {
        override fun read(): V = v
        override fun write(value: V) { v = value }
        fun direct(): Int = v.x
    }
    val a: State<V> = named
    val b: State<V> = anonymous
    return fun(): String {
        if (named.read().x != 1) return "named initial: " + named.read().x
        a.write(V(7))
        if (b.peek().x != 7) return "interface to anonymous: " + b.peek().x
        if (anonymous.direct() != 7) return "anonymous direct: " + anonymous.direct()
        b.write(V(19))
        if (a.peek().x != 19) return "anonymous to named: " + a.peek().x
        if (named.read().x != 19) return "named direct: " + named.read().x
        v = V(23)
        if (a.read().x != 23) return "outer to named: " + a.read().x
        if (b.peek().x != 23) return "outer to anonymous: " + b.peek().x
        val erased: Any = b.read()
        if ((erased as V).x != 23) return "erased return: $erased"
        return "OK"
    }
}

fun box(): String = captureMembers()()
