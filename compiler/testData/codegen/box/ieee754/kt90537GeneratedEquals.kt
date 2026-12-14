// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Native:2.4,2.5
// KT-90537: Fixed in 2.5.20-Beta2
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS:2.4
// KT-86954: Fixed in 2.5.0-Beta1
// WITH_STDLIB
// WORKS_WHEN_VALUE_CLASS
// ISSUE: KT-90537

data class Reading(val sensor: String, val value: Double)
data class FloatReading(val sensor: String, val value: Float)

OPTIONAL_JVM_INLINE_ANNOTATION
value class Celsius(val value: Double)

OPTIONAL_JVM_INLINE_ANNOTATION
value class FloatValue(val value: Float)

fun box(): String {
    val missing = Double.NaN
    val flipped = -missing
    if (!missing.isNaN() || !flipped.isNaN() || missing.toRawBits() == flipped.toRawBits()) {
        return "Fail: Double NaNs must have different bit patterns"
    }

    val reading = Reading("t", missing)
    val flippedReading = Reading("t", flipped)
    if (flippedReading != reading) return "Fail: data class Double equals"
    if (setOf(flippedReading, reading).size != 1) return "Fail: data class Double set"
    if (!listOf(flippedReading).contains(reading)) return "Fail: data class Double list contains"
    if (flippedReading.hashCode() != reading.hashCode()) return "Fail: data class Double hashCode"
    if (!flipped.equals(missing)) return "Fail: Double.equals control"
    if (Reading("t", 0.0) == Reading("t", -0.0)) return "Fail: data class Double signed zero"

    val floatMissing = Float.NaN
    val floatFlipped = -floatMissing
    if (!floatMissing.isNaN() || !floatFlipped.isNaN() || floatMissing.toRawBits() == floatFlipped.toRawBits()) {
        return "Fail: Float NaNs must have different bit patterns"
    }

    val floatReading = FloatReading("t", floatMissing)
    val flippedFloatReading = FloatReading("t", floatFlipped)
    if (flippedFloatReading != floatReading) return "Fail: data class Float equals"
    if (flippedFloatReading.hashCode() != floatReading.hashCode()) return "Fail: data class Float hashCode"
    if (FloatReading("t", 0.0f) == FloatReading("t", -0.0f)) return "Fail: data class Float signed zero"

    if (Celsius(flipped) != Celsius(missing)) return "Fail: value class Double equals"
    if (Celsius(flipped).hashCode() != Celsius(missing).hashCode()) return "Fail: value class Double hashCode"
    if (Celsius(0.0) == Celsius(-0.0)) return "Fail: value class Double signed zero"

    if (FloatValue(floatFlipped) != FloatValue(floatMissing)) return "Fail: value class Float equals"
    if (FloatValue(floatFlipped).hashCode() != FloatValue(floatMissing).hashCode()) return "Fail: value class Float hashCode"
    if (FloatValue(0.0f) == FloatValue(-0.0f)) return "Fail: value class Float signed zero"

    return "OK"
}
