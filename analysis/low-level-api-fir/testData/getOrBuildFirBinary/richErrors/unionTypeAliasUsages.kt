// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: AliasUsages
package test

error class Foo

error class Bar

error object Baz

@Target(AnnotationTarget.TYPE)
annotation class Ann

enum class Level { LOW, HIGH }

@Target(AnnotationTarget.TYPE)
annotation class AnnWithArguments(val name: String, val count: Int, val level: Level)

typealias ExtensionFunction = String.() -> Unit
typealias ContextFunction = context(String) () -> Unit
typealias ExtensionFunctionRes = (String.() -> Unit) | Foo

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

interface AliasUsages {
    fun errs(): Errs
    fun nullableErrs(): Errs?
    fun res(r: Res<String>): Res<S>
    fun nullableRes(r: Res<Int>?)
    fun <T> genericRes(r: Res<T>): Res<T>
    fun nestedRes(r: Res<Res<Int>>)
    fun unionInAliasArgument(l: L<String | Foo>)
    fun suspendInAliasArgument(l: L<suspend () -> Unit>)
    fun suspendUnionInAliasArgument(l: L<(suspend () -> Unit) | Foo>)
    fun annotatedAlias(l: @Ann L<String>)
    fun annotatedInAliasArgument(l: L<@Ann String>)
    fun annotatedUnionInAliasArgument(l: L<@Ann (String | Foo)>)
    fun annotatedPrimaryInAliasArgument(l: L<@Ann String | Foo>)
    fun annotatedErrorInAliasArgument(l: L<String | @Ann Foo>)
    fun annotationWithArgumentsInAliasArgument(l: L<@AnnWithArguments("name", 1, Level.HIGH) String>)
    fun extensionInAliasArgument(l: L<String.() -> Unit>)
    fun contextInAliasArgument(l: L<context(String) () -> Unit>)
    fun namedParameterInAliasArgument(l: L<(name: String) -> Unit>)
    fun extensionFunctionAlias(f: ExtensionFunction)
    fun contextFunctionAlias(f: ContextFunction)
    fun extensionFunctionUnionAlias(): ExtensionFunctionRes
    fun primaryAlias(): S | Foo
    fun aliasOfAliases(): SErrs
    fun aliasToAlias(): ErrsAlias
    fun aliasInUnion(): String | Errs
    fun nullableAliasInUnion(): Errs? | Baz
    fun nullablePrimaryAlias(): NullableRes
    fun functionAlias(): FunctionRes
    fun annotatedAlias(): AnnotatedRes
    fun starSuspendInAliasArgument(l: L<Work<*>>)
}
