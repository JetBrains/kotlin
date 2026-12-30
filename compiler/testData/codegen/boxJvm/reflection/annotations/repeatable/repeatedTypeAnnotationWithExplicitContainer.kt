// TARGET_BACKEND: JVM
// EMIT_JVM_TYPE_ANNOTATIONS
// WITH_STDLIB
// FULL_JDK

@Target(AnnotationTarget.TYPE)
@JvmRepeatable(J.Box::class)
annotation class J(val id: Int) {
    @Target(AnnotationTarget.TYPE)
    annotation class Box(val label: String = "", val value: Array<J>)
}

class C {
    fun first(): @J.Box("first", [J(1), J(2)]) @J(3) @J(4) String = ""
    fun middle(): @J(1) @J.Box("middle", [J(2), J(3)]) @J(4) String = ""
    fun last(): @J(1) @J(2) @J.Box("last", [J(3), J(4)]) String = ""
}

fun box(): String {
    for (name in listOf("first", "middle", "last")) {
        val type = C::class.java.getDeclaredMethod(name).annotatedReturnType
        val container = type.annotations.single() as J.Box
        check(container.label == name)
        check(container.value.map { it.id } == listOf(1, 2, 3, 4))
    }
    return "OK"
}
