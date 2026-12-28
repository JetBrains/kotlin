// TARGET_BACKEND: JVM
// IGNORE_BACKEND: JVM
// ^ KT-93139: constant evaluation compares Double and Float by total order instead of IEEE 754

@Retention(AnnotationRetention.RUNTIME)
annotation class Flags(
    val zeroEq: Boolean,
    val zeroLt: Boolean,
    val nanEq: Boolean,
    val nanNe: Boolean,
    val nanGt: Boolean,
    val nanEqF: Boolean,
    val zeroLtF: Boolean,
)

@Flags(
    zeroEq = -0.0 == 0.0,
    zeroLt = -0.0 < 0.0,
    nanEq = Double.NaN == Double.NaN,
    nanNe = Double.NaN != Double.NaN,
    nanGt = Double.NaN > 1.0,
    nanEqF = Float.NaN == Float.NaN,
    zeroLtF = -0.0f < 0.0f,
)
class A

fun box(): String {
    val flags = A::class.java.getAnnotation(Flags::class.java)
    if (!flags.zeroEq) return "Fail zeroEq"
    if (flags.zeroLt) return "Fail zeroLt"
    if (flags.nanEq) return "Fail nanEq"
    if (!flags.nanNe) return "Fail nanNe"
    if (flags.nanGt) return "Fail nanGt"
    if (flags.nanEqF) return "Fail nanEqF"
    if (flags.zeroLtF) return "Fail zeroLtF"
    return "OK"
}
