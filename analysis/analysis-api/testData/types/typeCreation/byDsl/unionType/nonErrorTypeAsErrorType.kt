// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun foo(primary: String, nonError: Int) {
    prim<caret_primary>ary
    non<caret_nonError>Error
}
