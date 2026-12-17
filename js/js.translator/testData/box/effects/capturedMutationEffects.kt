// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

// FUNCTION_HAS_EFFECTS: function=runCapture$bump WRITE
@JsExport
fun runCapture(): Int {
    var n = 0
    fun bump(): Int { ++n; return n }
    class Holder { val unused = bump() }
    Holder()
    return n
}

fun box(): String {
    val actual = runCapture()
    if (actual != 1) return "Captured concrete helper: expected 1, got $actual"
    return "OK"
}
