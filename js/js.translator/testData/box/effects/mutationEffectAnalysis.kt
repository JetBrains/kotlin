// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

class Target(var n: Int)

class PureCell(val n: Int)

class Snapshot(target: Target) {
    val value = target.n
}

class MutateInput(target: Target) {
    init {
        target.n = 7
    }
}

var escaped: Escape? = null

class Escape {
    init {
        escaped = this
    }
}

fun writeInput(target: Target): Int {
    target.n = 7
    return 3
}

// FUNCTION_HAS_EFFECTS: function=makePure PURE
@JsExport
fun makePure(n: Int): Any = PureCell(n)

// FUNCTION_HAS_EFFECTS: function=keepSnapshot READ
@JsExport
fun keepSnapshot(target: Target): Any = Snapshot(target)

// FUNCTION_HAS_EFFECTS: function=makeInput WRITE
@JsExport
fun makeInput(target: Target): Any = MutateInput(target)

// FUNCTION_HAS_EFFECTS: function=makeEscape WRITE
@JsExport
fun makeEscape(): Any = Escape()

// FUNCTION_HAS_EFFECTS: function=localRhs WRITE
@JsExport
fun localRhs(target: Target): Int {
    var x = 0
    x = writeInput(target)
    return x
}

fun box(): String = "OK"
