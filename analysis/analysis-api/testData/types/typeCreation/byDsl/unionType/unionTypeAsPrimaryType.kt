// LANGUAGE: +RichErrors
// RENDER_PRETTY_ONLY
error class NotFound
error object AccessDenied

fun foo(primary: String | NotFound, error2: AccessDenied) {
    prim<caret_primary>ary
    err<caret_error2>or2
}
