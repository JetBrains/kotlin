// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

typealias Never = Nothing

fun foo(never: Never, error1: NotFound, error2: AccessDenied) {
    nev<caret_never>er
    err<caret_error1>or1
    err<caret_error2>or2
}
