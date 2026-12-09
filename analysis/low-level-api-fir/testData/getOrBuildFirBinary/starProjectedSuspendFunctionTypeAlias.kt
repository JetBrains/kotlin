// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` renders the deserialized `suspend () -> *` differently from the decompiled `suspend () -> kotlin.Any?`
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtProperty
package test

typealias MySuspendAlias<T> = suspend () -> T

val starProjectedReturnType: MySuspendAlias<*>
    get() = null!!
