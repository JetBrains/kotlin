// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun foo(union: String | NotFound, nullableUnion: String? | NotFound, error2: AccessDenied) {
    uni<caret_union>on
    nullable<caret_nullableUnion>Union
    err<caret_error2>or2
}
