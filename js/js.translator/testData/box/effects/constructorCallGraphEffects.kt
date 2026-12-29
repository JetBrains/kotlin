// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

var trace = ""

fun record(tag: String): Int {
    trace += tag
    return 0
}

class Leaf {
    init {
        record("L")
    }
}

class Root {
    val child = Leaf()
}

open class Base {
    init {
        record("B")
    }
}

class Derived(n: Int) : Base() {
    constructor() : this(0)
}

class CycleNode(n: Int) {
    val value = cycle(n)
}

fun cycle(n: Int): Int = if (n > 0) CycleNode(n - 1).value else {
    record("C")
    7
}

// FUNCTION_HAS_EFFECTS: function=makeRoot WRITE
@JsExport
fun makeRoot(): Any = Root()

// FUNCTION_HAS_EFFECTS: function=makePrimary WRITE
@JsExport
fun makePrimary(): Any = Derived(1)

// FUNCTION_HAS_EFFECTS: function=makeSecondary WRITE
@JsExport
fun makeSecondary(): Any = Derived()

// FUNCTION_HAS_EFFECTS: function=makeCycle WRITE
@JsExport
fun makeCycle(n: Int): Any = CycleNode(n)

fun box(): String = "OK"
