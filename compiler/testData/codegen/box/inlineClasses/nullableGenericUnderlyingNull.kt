// ISSUE: KT-89984
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS:2.4,2.5
// ^^^ Not a forward compatibility breach, but an effect of the test unmuted for K/JS after the fix of KT-89984:
//     K/JS backends before 2.5.20 do not box a nullable value class whose underlying type is a type parameter with a nullable upper bound.
//     The test fails the same way when both stages are 2.5.0.
// WITH_STDLIB
// WORKS_WHEN_VALUE_CLASS

OPTIONAL_JVM_INLINE_ANNOTATION
value class Wrapper<T>(val value: T)

OPTIONAL_JVM_INLINE_ANNOTATION
value class BoundedByNullable<T : String?>(val value: T)

fun <T> id(t: T) = t

fun box(): String {
    val wrapper: Wrapper<Int?>? = Wrapper(null)
    if (wrapper == null) return "Fail 1"
    if (wrapper.toString() != "Wrapper(value=null)") return "Fail 2"
    if (id(wrapper) == null) return "Fail 3"
    val bounded: BoundedByNullable<String?>? = BoundedByNullable(null)
    if (bounded == null) return "Fail 4"
    if (listOf<Wrapper<Int?>?>(Wrapper(null), null).map { it == null } != listOf(false, true)) return "Fail 5"
    return "OK"
}
