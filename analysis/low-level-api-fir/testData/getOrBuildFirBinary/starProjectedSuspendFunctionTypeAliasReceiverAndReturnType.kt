// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MySuspendExtension<T, R> = suspend T.() -> R

val starProjectedReceiverAndReturnType: MySuspendExtension<*, *>
    get() = null!!
