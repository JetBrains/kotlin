// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

typealias Text = String

fun foo(primary: Text, error1: NotFound) {
    prim<caret_primary>ary
    err<caret_error1>or1
}
