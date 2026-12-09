// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Aliases
package test

error class Foo

error class Bar

@Target(AnnotationTarget.TYPE)
annotation class Ann

class Aliases {
    typealias Errs = Foo | Bar
    typealias Res<T> = List<T> | Foo
    typealias S = String
    typealias SErrs = S | Errs
    typealias ErrsAlias = Errs
    typealias NullableRes = Int? | Foo
    typealias NullableErrs = Errs?
    typealias FunctionRes = (suspend () -> Unit) | Foo
    typealias AnnotatedRes = @Ann (@Ann String | Foo)
}
