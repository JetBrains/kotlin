// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// DECLARATION_INDEX: 1
// MAIN_FILE_NAME: UnionTypeParameterKt

error class Foo

@JvmName("overloadPrimary")
fun overload(p: String) {}

@JvmName("overloadUnion")
fun overload(p: String | Foo) {}
