// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno

error class NotFound

fun foo(error1: NotFound) {
    err<caret_error1>or1
}
