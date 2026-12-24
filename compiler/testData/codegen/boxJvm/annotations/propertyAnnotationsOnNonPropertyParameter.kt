// ISSUE: KT-91817
// TARGET_BACKEND: JVM
// WITH_REFLECT

import kotlin.reflect.full.primaryConstructor

annotation class Anno(val s: String)

class C(
    @field:Anno("") a: Int,
    @get:Anno("") b: Int,
    @set:Anno("") c: Int,
    @setparam:Anno("") d: Int,
    @property:Anno("") e: Int,
    @delegate:Anno("") f: Int,
    @param:Anno("") g: Int,
)

fun box(): String {
    val java = C::class.java.constructors.single().parameterAnnotations.map { it.size }
    if (java != listOf(0, 0, 0, 0, 0, 0, 1)) return "Fail Java: $java"

    val kotlin = C::class.primaryConstructor!!.parameters.map { it.annotations.size }
    if (kotlin != listOf(0, 0, 0, 0, 0, 0, 1)) return "Fail Kotlin: $kotlin"

    return "OK"
}
