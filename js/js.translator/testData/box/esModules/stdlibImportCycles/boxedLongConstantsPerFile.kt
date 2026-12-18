// TARGET_BACKEND: JS_IR
// ES_MODULES
// SPLIT_PER_FILE
// KJS_WITH_FULL_RUNTIME

private fun convert(value: Double): Long = value.toLong()
private fun increment(value: Long): Long = value.inc()
private fun decrement(value: Long): Long = value.dec()
private fun format(value: ULong, radix: Int): String = value.toString(radix)

fun box(): String {
    val maximum = convert(Double.POSITIVE_INFINITY)
    if (maximum != Long.MAX_VALUE) return "boxed maximum: $maximum"
    val minimum = convert(Double.NEGATIVE_INFINITY)
    if (minimum != Long.MIN_VALUE) return "boxed minimum: $minimum"
    val nan = convert(Double.NaN)
    if (nan != 0L) return "boxed NaN: $nan"

    val incremented = increment(5L)
    if (incremented != 6L) return "boxed ONE in increment: $incremented"
    val decremented = decrement(5L)
    if (decremented != 4L) return "boxed ONE in decrement: $decremented"

    val first = format(ULong.MAX_VALUE, 36)
    if (first != "3w5e11264sgsf") return "boxed formatting table first access: $first"
    val second = format(ULong.MAX_VALUE, 16)
    if (second != "ffffffffffffffff") return "boxed formatting table repeated access: $second"
    return "OK"
}
