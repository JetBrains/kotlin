// Foo
// ISSUE: KT-92231, KT-92577

@Target(AnnotationTarget.CLASS, AnnotationTarget.TYPE)
annotation class KtVararg(vararg val value: String)

@Target(AnnotationTarget.CLASS, AnnotationTarget.TYPE)
annotation class KtVarargWithDefault(vararg val value: String = ["foo"])

@KtVararg
@KtVarargWithDefault
class Foo {
    fun foo(): @KtVararg @KtVarargWithDefault String = ""
}
