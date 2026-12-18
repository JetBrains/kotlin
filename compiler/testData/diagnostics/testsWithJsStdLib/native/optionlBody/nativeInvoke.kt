// RUN_PIPELINE_TILL: CODEGEN
// DIAGNOSTICS: -DEPRECATION
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
fun String.foo(): Int
<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
fun String.bar(): Int = definedExternally

external object O {
    @nativeInvoke
    fun foo()
    @nativeInvoke
    fun bar() { definedExternally }
}
