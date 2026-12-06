// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun foo(errors: NotFound | AccessDenied, nullableErrors: (NotFound | AccessDenied)?, nullablePrimary: String? | NotFound) {
    err<caret_errors>ors
    nullable<caret_nullableErrors>Errors
    nullable<caret_nullablePrimary>Primary
}
