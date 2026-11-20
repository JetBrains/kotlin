// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: TypeReferences
// RENDER_TYPE_REFERENCES
package test

error class Foo

error class Bar

typealias S = String
typealias Errs = Foo | Bar
typealias Res<T> = List<T> | Foo

interface TypeReferences {
    fun components(p: S | Foo): String | Foo | Bar
    fun typeArgumentInComponent(p: List<S> | Foo)
    fun nullableUnion(p: (S | Foo)?)
    fun aliasToUnion(p: Errs, q: Res<S>)
    fun <T> typeParameterComponent(p: T | Foo): Map<S, T | Foo>
}
