// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MySuspendFunction<T, R> = suspend (T) -> R

val starProjectedParameterAndReturnType: MySuspendFunction<*, *>
    get() = null!!
