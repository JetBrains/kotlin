// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

package foo

@Target(AnnotationTarget.TYPE)
annotation class Anno

class Kotlin {
    @JvmField
    val string: suspend () -> @Anno String = TODO()

    @JvmField
    val list: suspend () -> List<@Anno Number> = TODO()

    // This annotation should be omitted, as Nothing is converted to an unbounded wildcard
    @JvmField
    val nothing: suspend () -> @Anno Nothing = TODO()
}
