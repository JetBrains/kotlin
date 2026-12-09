// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// DECLARATION_INDEX: 1
// MAIN_FILE_NAME: SecondErrorTypeParameterKt

error class Error1

error class Error2

@JvmName("overloadError1")
fun overload(p: String | Error1) {}

@JvmName("overloadError2")
fun overload(p: String | Error2) {}
