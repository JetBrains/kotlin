// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Annotations
package test

error class Foo

@Target(AnnotationTarget.TYPE)
annotation class Ann

@Target(AnnotationTarget.TYPE)
annotation class AnnWithArgument(val value: String)

interface Annotations {
    fun annotatedPrimary(): @Ann String | Foo
    fun annotatedUnion(): @Ann (String | Foo)
    fun annotatedUnionAndPrimary(): @AnnWithArgument("union") (@AnnWithArgument("primary") String | Foo)
    fun annotatedNullablePrimary(): @Ann (@Ann String? | Foo)
    fun annotatedFunctionTypePrimary(): @Ann ((@Ann suspend () -> Unit) | Foo)
    fun annotatedNullableSuspendFunctionTypePrimary(): @Ann (suspend () -> Unit)? | Foo
    fun <T> annotatedDefinitelyNotNullPrimary(t: T & Any): @Ann ((@Ann T) & Any | Foo)
    fun annotatedErrorComponent(): String | @Ann Foo
    fun annotatedParameter(p: @Ann (String | Foo))
    fun (@Ann (String | Foo)).annotatedReceiver()
}
