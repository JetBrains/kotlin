// TARGET_BACKEND: JVM
// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// WITH_STDLIB
// FULL_JDK

// MODULE: lib
// FILE: lib.kt
package foo

@Repeatable
@Target(AnnotationTarget.TYPE)
annotation class Repeated(val value: String)

@JvmInline
value class Z(val value: @Repeated("underlying1") @Repeated("underlying2") String)

// MODULE: bridge(lib)
// FILE: bridge.kt
package bridge

fun underlyingOnly(): foo.Z = foo.Z("")

// MODULE: main(lib, bridge)
// FILE: main.kt
package bar

import foo.Repeated
import foo.Z

fun f(): @Repeated("returned1") @Repeated("returned2") Z = Z("")

fun box(): String {
    val underlyingType = Z::class.java.getDeclaredMethod("getValue").annotatedReturnType
    check(underlyingType.annotations.size == 1)
    check(underlyingType.getAnnotationsByType(Repeated::class.java).map { it.value } == listOf("underlying1", "underlying2"))

    val libraryOnlyType = Class.forName("bridge.BridgeKt").getDeclaredMethod("underlyingOnly").annotatedReturnType
    check(libraryOnlyType.annotations.size == 1)
    check(libraryOnlyType.getAnnotationsByType(Repeated::class.java).map { it.value } == listOf("underlying1", "underlying2"))

    val returnType = Class.forName("bar.MainKt").getDeclaredMethod("f").annotatedReturnType
    check(returnType.annotations.size == 1)
    check(returnType.getAnnotationsByType(Repeated::class.java).map { it.value } ==
            listOf("returned1", "returned2", "underlying1", "underlying2"))
    return "OK"
}
