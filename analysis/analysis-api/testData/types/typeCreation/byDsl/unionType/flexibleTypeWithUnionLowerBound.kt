// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun foo(union: String | NotFound, nullableAny: Any?, error2: AccessDenied) {
    uni<caret_union>on
    nullable<caret_nullableAny>Any
    err<caret_error2>or2
}
