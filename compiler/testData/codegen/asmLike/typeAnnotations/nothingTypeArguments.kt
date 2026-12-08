// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

package foo

@Target(AnnotationTarget.TYPE)
annotation class Anno

class Kotlin {
    // All three annotations should be omitted: the JVM types are raw List and Map.
    @JvmField
    val nothing: List<@Anno Nothing> = TODO()

    @JvmField
    val nullableNothing: List<@Anno Nothing?> = TODO()

    @JvmField
    val map: Map<Nothing, @Anno String> = TODO()

    // The annotation on the raw List itself should be preserved.
    @JvmField
    val annotatedList: @Anno List<@Anno Nothing> = TODO()

    // Only the inner List's arguments are erased; the annotation on that List survives.
    @JvmField
    val nested: List<@Anno List<@Anno Nothing>> = TODO()

    // Contravariant Nothing is an unbounded wildcard, so this annotation should be omitted.
    @JvmField
    val contravariant: Comparable<@Anno Nothing> = TODO()
}
