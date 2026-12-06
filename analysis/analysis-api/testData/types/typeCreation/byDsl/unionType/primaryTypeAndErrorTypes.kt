// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun foo(primary: String, error1: NotFound, error2: AccessDenied) {
    prim<caret_primary>ary
    err<caret_error1>or1
    err<caret_error2>or2
}
