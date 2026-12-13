// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MySuspendConsumer<T> = suspend (T) -> Unit

val starProjectedParameterType: MySuspendConsumer<*>
    get() = null!!
