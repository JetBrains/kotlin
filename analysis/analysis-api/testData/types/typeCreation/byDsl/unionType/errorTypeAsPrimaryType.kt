// LANGUAGE: +RichErrors
// RENDER_PRETTY_ONLY
error class NotFound
error object AccessDenied

fun foo(error1: NotFound, error2: AccessDenied) {
    err<caret_error1>or1
    err<caret_error2>or2
}
