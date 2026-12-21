// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

package foo

import kotlin.reflect.KFunction1

@Target(AnnotationTarget.TYPE)
annotation class Anno

// 23 inputs: P followed by 22 Int parameters. Runtime type for it is FunctionN<R>
typealias F23<P, R> = (
    P,
    Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int,
    Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int
) -> R

// 22 inputs: P followed by 21 Int parameters.
typealias S22<P, R> = suspend (
    P,
    Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int,
    Int, Int, Int, Int, Int, Int, Int, Int, Int, Int
) -> R

class Kotlin {
    // Expected path: 0;
    @JvmField
    val bigArityReturn: F23<Int, @Anno String> = TODO()

    // This annotation should be omitted.
    @JvmField
    val bigArityParameter: F23<@Anno Int, String> = TODO()

    // Expected path: 0;
    @JvmField
    val kFunctionReturn: KFunction1<Int, @Anno String> = TODO()

    // This annotation should be omitted.
    @JvmField
    val kFunctionParameter: KFunction1<@Anno Int, String> = TODO()

    // This annotation should be omitted: the JVM signature should be FunctionN<Object>.
    @JvmField
    val bigAritySuspendReturn: S22<Int, @Anno String> = TODO()
}
