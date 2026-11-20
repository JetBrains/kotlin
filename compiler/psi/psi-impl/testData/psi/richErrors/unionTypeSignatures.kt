// LANGUAGE: +RichErrors
package test

error class Foo

error object Bar

class Outer<T> {
    inner class Inner<R>
}

@Target(AnnotationTarget.TYPE)
annotation class Ann

fun returnType(): String | Foo = ""
fun valueParameter(p: String | Foo) {}
fun varargParameter(vararg p: String | Foo) {}
val property: String | Foo = ""
var mutableProperty: Int | Foo = 0
fun (String | Foo).functionReceiver() {}
val (String | Foo).propertyReceiver: Int get() = 0
context(c: String | Foo) fun contextParameter() {}
fun <T : CharSequence | Foo> typeParameterBound() {}
fun <T : Any? | Foo> nullableAnyPrimaryBound() {}
fun <T> whereBound() where T : CharSequence | Foo, T : Comparable<T> {}
fun typeArguments(p: List<String | Foo>): Map<in String | Foo, out Int | Bar>? = null
fun functionTypeParameter(p: (String | Foo) -> Unit) {}
fun namedFunctionTypeParameter(p: (value: String | Foo) -> Unit) {}
fun functionTypeReturn(p: () -> String | Foo) {}
fun functionTypeReceiver(p: (String | Foo).() -> Unit) {}

fun nullablePrimary(): String? | Foo = null
fun <X, Y> innerPrimary(): Outer<X>.Inner<Y>? | Foo = null
fun <T> typeParameterPrimary(t: T): T | Foo = t
fun <T> definitelyNotNullPrimary(t: T & Any): T & Any | Foo = t
fun functionTypePrimary(): (() -> Unit) | Foo = {}
fun suspendFunctionTypePrimary(): (suspend () -> Unit) | Foo = Foo()
fun nullableFunctionTypePrimary(): (() -> Unit)? | Foo = null
fun extensionFunctionTypePrimary(): (String.(Int) -> Unit) | Foo = Foo()
fun <T> definitelyNotNullReceiverPrimary(): ((T & Any).() -> Unit) | Foo = Foo()
fun errorsOnly(): Foo | Bar = Bar
fun nullableErrorsOnly(): (Foo | Bar)? = null
fun severalErrors(): Int | Foo | Bar = 0
fun richErrorComponent(): Int | RichError = 0
fun <E : RichError> typeParameterError(e: E): String | E | Foo = e
fun <E : RichError> typeParameterErrorOnly(e: E): E | Foo = e

fun annotatedPrimary(): @Ann String | Foo = ""
fun annotatedUnion(): @Ann (String | Foo) = ""
fun annotatedUnionAndPrimary(): @Ann (@Ann String | Foo) = ""
fun annotatedNullablePrimary(): @Ann (@Ann String? | Foo) = null
fun annotatedFunctionTypePrimary(): @Ann ((@Ann suspend () -> Unit) | Foo) = Foo()
fun <T> annotatedDefinitelyNotNullPrimary(t: T & Any): @Ann ((@Ann T) & Any | Foo) = t
fun annotatedErrorComponent(): String | @Ann Foo = ""
fun (@Ann (String | Foo)).annotatedReceiver() {}
