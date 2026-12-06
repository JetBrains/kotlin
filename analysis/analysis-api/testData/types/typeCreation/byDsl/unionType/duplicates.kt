// LANGUAGE: +RichErrors
// RENDER_PRETTY_ONLY
error class NotFound
error object AccessDenied

fun foo(primary: String, error1: NotFound) {
    prim<caret_primary>ary
    err<caret_error1>or1
}
