// WITH_STDLIB
// WORKS_WHEN_VALUE_CLASS

OPTIONAL_JVM_INLINE_ANNOTATION
value class IC(val x: Int)

OPTIONAL_JVM_INLINE_ANNOTATION
value class S(val s: String)

OPTIONAL_JVM_INLINE_ANNOTATION
value class N(val s: String?)

fun <T> id(t: T): T = t

fun elvisIC(x: IC?): IC? = x ?: IC(0)
fun elvisS(x: S?): S? = x ?: S("default")
fun elvisN(x: N?): N? = x ?: N(null)
fun elvisInt(x: Int?): Int? = x ?: 0

fun localIC(x: IC?): Any? {
    val local: IC? = x ?: IC(0)
    return local
}

fun argumentS(x: S?): S? = id<S?>(x ?: S("default"))

fun box(): String {
    if (elvisIC(IC(1)) != IC(1)) return "Fail 1"
    if (elvisIC(null) != IC(0)) return "Fail 2"
    if (elvisS(S("a")) != S("a")) return "Fail 3"
    if (elvisS(null) != S("default")) return "Fail 4"
    if (elvisN(N("b")) != N("b")) return "Fail 5"
    if (elvisN(N(null)) != N(null)) return "Fail 6"
    if (elvisN(null) != N(null)) return "Fail 7"
    if (elvisInt(1000) != 1000) return "Fail 8"
    if (elvisInt(null) != 0) return "Fail 9"
    if (localIC(IC(2)) != IC(2)) return "Fail 10"
    if (localIC(null) != IC(0)) return "Fail 11"
    if (argumentS(S("c")) != S("c")) return "Fail 12"
    if (argumentS(null) != S("default")) return "Fail 13"
    return "OK"
}
