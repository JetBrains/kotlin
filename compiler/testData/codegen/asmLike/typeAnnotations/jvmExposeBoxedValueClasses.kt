// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

@file:OptIn(ExperimentalStdlibApi::class)

package foo

@Target(AnnotationTarget.TYPE)
annotation class Anno(val value: String)

@JvmInline
value class Reordered<T>(val value: Map<Int, T>)

@JvmInline
value class Phantom<T>(val value: Int)

@JvmExposeBoxed
fun exposed(
    p: Reordered<@Anno("p") String>,
    q: Phantom<@Anno("q") String>,
): Reordered<@Anno("return") String> = TODO()
