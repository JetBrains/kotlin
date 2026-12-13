// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MyAlias<T> = () -> T

val starProjectedFunctionTypeAlias: MyAlias<*>
    get() = null!!
