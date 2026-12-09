// LANGUAGE: +RichErrors
package test

error class Foo

error class Bar

error object Baz

@Target(AnnotationTarget.TYPE)
annotation class Ann

typealias Errs = Foo | Bar
typealias Res<T> = List<T> | Foo
typealias S = String
typealias SErrs = S | Errs
typealias ErrsAlias = Errs
typealias NullableRes = Int? | Foo
typealias FunctionRes = (() -> Unit) | Foo
typealias AnnotatedRes = @Ann (@Ann String | Foo)
typealias L<T> = List<T>
typealias Work<T> = suspend (T) -> Unit

fun errs(): Errs = Foo()
fun nullableErrs(): Errs? = null
fun res(r: Res<String>): Res<S> = r
fun nullableRes(r: Res<Int>?) {}
fun <T> genericRes(r: Res<T>): Res<T> = r
fun nestedRes(r: Res<Res<Int>>) {}
fun unionInAliasArgument(l: L<String | Foo>) {}
fun primaryAlias(): S | Foo = ""
fun aliasOfAliases(): SErrs = ""
fun aliasToAlias(): ErrsAlias = Foo()
fun aliasInUnion(): String | Errs = ""
fun nullableAliasInUnion(): Errs? | Baz = Baz
fun nullablePrimaryAlias(): NullableRes = null
fun functionAlias(): FunctionRes = {}
fun annotatedAlias(): AnnotatedRes = ""
fun starSuspendInAliasArgument(l: L<Work<*>>) {}
