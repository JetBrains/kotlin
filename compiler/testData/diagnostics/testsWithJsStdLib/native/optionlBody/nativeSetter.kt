// RUN_PIPELINE_TILL: CODEGEN
// DIAGNOSTICS: -DEPRECATION
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
fun String.foo(n: Int, v: Any)
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
fun String.bar(n: Int, v: Any) {}


external class C {
    @nativeSetter
    fun foo(d: Double, v: Any): Any
    @nativeSetter
    fun bar(d: Double, v: Any): Any = definedExternally
}
