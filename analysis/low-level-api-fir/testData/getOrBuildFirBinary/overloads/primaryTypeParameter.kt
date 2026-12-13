// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// DECLARATION_INDEX: 0
// MAIN_FILE_NAME: PrimaryTypeParameterKt

error class Foo

@JvmName("overloadPrimary")
fun overload(p: String) {}

@JvmName("overloadUnion")
fun overload(p: String | Foo) {}
