// RUN_PIPELINE_TILL: FRONTEND
// DIAGNOSTICS: -UNUSED_PARAMETER, -DEPRECATION

fun foo() {
    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set(a: String, v: Int) {}

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set2(a: Number, v: String?): Any? = null

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set3(a: Double, v: String) = "OK"

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set4(a: Double, v: String): Any = 1

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set5(a: Double, v: String): CharSequence = "OK"

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set6(a: Double, v: String): <!NATIVE_SETTER_WRONG_RETURN_TYPE!>Number<!> = 1

    <!NATIVE_INDEXER_WRONG_PARAMETER_COUNT!><!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set(<!NATIVE_INDEXER_KEY_SHOULD_BE_STRING_OR_NUMBER!>a: Any<!>): Int?<!> = 1

    <!NATIVE_INDEXER_WRONG_PARAMETER_COUNT!><!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set2(): String?<!> = "OK"

    <!NATIVE_INDEXER_WRONG_PARAMETER_COUNT!><!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Int.set3(<!NATIVE_INDEXER_KEY_SHOULD_BE_STRING_OR_NUMBER!>a: Any<!>, b: Int, c: Any?)<!> {}

    <!NATIVE_ANNOTATION_ON_EXTENSION_FUN_WARNING!>@nativeSetter<!>
    fun Any.<!NATIVE_SETTER_WRONG_RETURN_TYPE!>foo<!>(<!NATIVE_INDEXER_CAN_NOT_HAVE_DEFAULT_ARGUMENTS!>a: Double = 0.0<!>, <!NATIVE_INDEXER_CAN_NOT_HAVE_DEFAULT_ARGUMENTS!>v: String? = null<!>) = "OK"
}
