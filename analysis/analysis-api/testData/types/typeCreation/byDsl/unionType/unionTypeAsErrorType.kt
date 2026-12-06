// LANGUAGE: +RichErrors
// RENDER_PRETTY_ONLY
error class NotFound
error object AccessDenied

fun foo(primary: String, errors: NotFound | AccessDenied) {
    prim<caret_primary>ary
    err<caret_errors>ors
}
