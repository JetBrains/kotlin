// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

typealias Errors = NotFound | AccessDenied

fun foo(errors: Errors) {
    err<caret_errors>ors
}
