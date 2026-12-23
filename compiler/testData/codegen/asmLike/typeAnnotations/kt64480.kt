// ISSUE: KT-64480
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB
// FULL_JDK

@Target(AnnotationTarget.TYPE)
@Repeatable
annotation class Anno

fun foo(): @Anno @Anno Unit {}

@Target(AnnotationTarget.TYPE)
@JvmRepeatable(J.Box::class)
annotation class J {
    @Target(AnnotationTarget.TYPE)
    annotation class Box(val value: Array<J>)
}

fun f34(): @J @J @J.Box([J()]) String = ""

fun single(): @J @J.Box([J()]) String = ""
fun distinctPaths(): @J @J List<@J.Box([J()]) String> = emptyList()

@Target(AnnotationTarget.TYPE)
@JvmRepeatable(K.Box::class)
annotation class K(val id: Int) {
    @Target(AnnotationTarget.TYPE)
    annotation class Box(val label: String = "", val value: Array<K> = [K(2)])
}

fun explicitValue(): @K(1) @K.Box(label = "kept", value = [K(2)]) @K(3) String = ""
fun defaultValue(): @K.Box @Anno @K(1) @K(3) String = ""
