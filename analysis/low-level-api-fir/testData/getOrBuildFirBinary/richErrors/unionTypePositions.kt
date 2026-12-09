// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't support union types
// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Positions
// RENDER_TYPE_REFERENCES
package test

error class Foo

error object Bar

abstract class Positions<T : CharSequence | Foo>(val constructorProperty: String | Foo, constructorParameter: Int | Foo) {
    abstract fun returnType(): String | Foo
    abstract fun valueParameter(p: String | Foo)
    abstract fun varargParameter(vararg p: String | Foo)
    abstract val property: String | Foo
    abstract var mutableProperty: Int | Foo
    abstract fun (String | Foo).functionReceiver()
    abstract val (String | Foo).propertyReceiver: Int
    context(c: String | Foo) abstract fun contextParameter()
    context(c: String | Foo) abstract val contextProperty: Int
    abstract fun <S : CharSequence | Foo> typeParameterBound()
    abstract fun <S : Any? | Foo> nullableAnyPrimaryBound()
    abstract fun <S> whereBound() where S : CharSequence | Foo
    abstract fun typeArguments(p: List<String | Foo>): Map<in String | Foo, out Int | Bar>
    abstract fun functionTypeParameter(p: (String | Foo) -> Unit)
    abstract fun namedFunctionTypeParameter(p: (value: String | Foo) -> Unit)
    abstract fun functionTypeReturn(p: () -> String | Foo)
    abstract fun functionTypeReceiver(p: (String | Foo).() -> Unit)
}
