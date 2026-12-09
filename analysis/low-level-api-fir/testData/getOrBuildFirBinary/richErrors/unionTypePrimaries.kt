// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Primaries
package test

error class Foo

error object Bar

class Outer<T> {
    inner class Inner<R>
}

interface Primaries {
    fun nullablePrimary(): String? | Foo
    fun <X, Y> innerPrimary(): Outer<X>.Inner<Y>? | Foo
    fun <T> typeParameterPrimary(t: T): T | Foo
    fun <T> nullableTypeParameterPrimary(t: T): T? | Foo
    fun <T> definitelyNotNullPrimary(t: T & Any): T & Any | Foo
    fun functionTypePrimary(): (() -> Unit) | Foo
    fun suspendFunctionTypePrimary(): (suspend () -> Unit) | Foo
    fun nullableFunctionTypePrimary(): (() -> Unit)? | Foo
    fun extensionFunctionTypePrimary(): (String.(Int) -> Unit) | Foo
    fun errorsOnly(): Foo | Bar
    fun nullableErrorsOnly(): (Foo | Bar)?
    fun severalErrors(): Int | Foo | Bar
    fun richErrorComponent(): Int | RichError
    fun <E : RichError> typeParameterError(e: E): String | E | Foo
    fun <E : RichError> typeParameterErrorOnly(e: E): E | Foo
}
