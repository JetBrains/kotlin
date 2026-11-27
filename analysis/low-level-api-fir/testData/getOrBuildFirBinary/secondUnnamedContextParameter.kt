// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't choose the right one of several unnamed context parameters `_`
// LANGUAGE: +ContextParameters
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtParameter
// DECLARATION_INDEX: 1

context(_: String, _: Int)
fun secondUnnamedContextParameter() {}
