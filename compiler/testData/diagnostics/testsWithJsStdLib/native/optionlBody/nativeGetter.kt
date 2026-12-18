// RUN_PIPELINE_TILL: CODEGEN
// DIAGNOSTICS: -DEPRECATION
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeGetter<!>
fun String.foo(n: Int): Int?
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeGetter<!>
fun String.bar(n: Int): Int? = definedExternally


external interface T {
    @nativeGetter
    fun foo(d: Double): String?
    @nativeGetter
    fun bar(d: Double): String?
}
