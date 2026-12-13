// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MySuspendAlias<T> = suspend () -> T

val starProjectedReturnType: MySuspendAlias<*>
    get() = null!!
