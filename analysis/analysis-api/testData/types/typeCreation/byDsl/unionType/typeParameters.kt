// LANGUAGE: +RichErrors
fun <T : NonError?, E : RichError> foo(primary: T, error1: E) {
    prim<caret_primary>ary
    err<caret_error1>or1
}
