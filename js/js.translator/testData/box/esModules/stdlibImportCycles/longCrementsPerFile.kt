// TARGET_BACKEND: JS_IR, JS_IR_ES6
// ES_MODULES
// SPLIT_PER_FILE
// KJS_WITH_FULL_RUNTIME

private fun incrementLong(value: Long): Long = value.inc()
private fun decrementLong(value: Long): Long = value.dec()
private fun incrementULong(value: ULong): ULong = value.inc()
private fun decrementULong(value: ULong): ULong = value.dec()

fun box(): String {
    val signedIncrement = incrementLong(Long.MAX_VALUE)
    if (signedIncrement != Long.MIN_VALUE) return "Long.inc: expected ${Long.MIN_VALUE}, actual $signedIncrement"

    val signedDecrement = decrementLong(Long.MIN_VALUE)
    if (signedDecrement != Long.MAX_VALUE) return "Long.dec: expected ${Long.MAX_VALUE}, actual $signedDecrement"

    val unsignedIncrement = incrementULong(ULong.MAX_VALUE)
    if (unsignedIncrement != 0UL) return "ULong.inc: expected 0, actual $unsignedIncrement"

    val unsignedDecrement = decrementULong(0UL)
    if (unsignedDecrement != ULong.MAX_VALUE) return "ULong.dec: expected ${ULong.MAX_VALUE}, actual $unsignedDecrement"

    return "OK"
}
