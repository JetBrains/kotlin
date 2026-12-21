// RUN_PIPELINE_TILL: CODEGEN
// DIAGNOSTICS: -UNUSED_PARAMETER, -DEPRECATION

fun foo() {
    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
    fun Int.ext() = 1

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
    fun Int.invoke(a: String, b: Int) = "OK"
}
