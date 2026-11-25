// ISSUE: KT-86965, KT-92220
// WITH_STDLIB
// WORKS_WHEN_VALUE_CLASS

OPTIONAL_JVM_INLINE_ANNOTATION
value class V(val x: Int)

fun read(value: V?): Int = value?.x?.inc() ?: -1

OPTIONAL_JVM_INLINE_ANNOTATION
value class S(val value: String)

fun boxedString(value: String?): Any? = value?.let { S(it) } ?: null

fun box(): String {
    if (read(null) != -1) return "Fail value-class chain: null"
    if (read(V(41)) != 42) return "Fail value-class chain: non-null"
    val boxed = boxedString("x")
    if (boxed !is S) return "Fail boxed String: wrapper lost"
    if (boxed.value != "x") return "Fail boxed String: ${boxed.value}"
    if (boxedString(null) != null) return "Fail boxed String: null"
    return "OK"
}
