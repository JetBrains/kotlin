// RUN_PIPELINE_TILL: FRONTEND
// DIAGNOSTICS: -UNUSED_PARAMETER, -DEPRECATION

external interface I

external class C {
    <!WRONG_EXTERNAL_DECLARATION!>@nativeInvoke
    fun I.memberExtension(a: Int): Int<!>
}

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
fun I.withBody(a: Int): Int = 1

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
operator fun C.invoke(a: Int): Int = 1

<!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
fun I.withDefinedExternally(a: Int): Int = definedExternally

<!WRONG_EXTERNAL_DECLARATION!><!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeInvoke<!>
external fun I.externalExtension(a: Int): Int<!>
