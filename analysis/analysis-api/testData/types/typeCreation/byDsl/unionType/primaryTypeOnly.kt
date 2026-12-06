// LANGUAGE: +RichErrors
// RENDER_PRETTY_ONLY
error class NotFound
error object AccessDenied

fun foo(primary: String) {
    prim<caret_primary>ary
}
