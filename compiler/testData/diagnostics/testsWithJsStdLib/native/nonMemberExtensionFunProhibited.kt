// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ProhibitNativeAnnotationsOnNonMemberExtensions
// DIAGNOSTICS: -UNUSED_PARAMETER, -DEPRECATION
// ISSUE: KT-90143

external class A

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeInvoke<!>
fun A.invoke(a: String): Int = definedExternally

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeGetter<!>
fun A.get(a: String): Any? = definedExternally

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeSetter<!>
fun A.set(a: String, v: Any?) {}

fun foo() {
    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeInvoke<!>
    fun A.localInvoke(a: String): Int = 0

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeGetter<!>
    fun A.localGet(a: Int): Any? = null

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_ERROR!>@nativeSetter<!>
    fun A.localSet(a: Int, v: Any?) {}
}
