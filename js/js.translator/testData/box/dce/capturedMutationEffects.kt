// ONLY_IR_DCE
// ENABLE_UNUSED_PROPERTY_DCE

fun runCapture(): Int {
    var n = 0

    fun bump(): Int {
        ++n
        return n
    }

    class Holder {
        val unused = bump()
    }

    Holder()
    return n
}

fun box(): String {
    val actual = runCapture()
    if (actual != 1) return "Captured concrete helper: expected 1, got $actual"
    return "OK"
}
