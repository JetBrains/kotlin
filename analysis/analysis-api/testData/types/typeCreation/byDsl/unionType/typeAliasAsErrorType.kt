// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

typealias Missing = NotFound

fun foo(primary: String, error1: Missing) {
    prim<caret_primary>ary
    err<caret_error1>or1
}
