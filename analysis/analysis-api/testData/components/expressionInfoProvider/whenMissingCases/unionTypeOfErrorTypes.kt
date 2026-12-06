// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun test(value: NotFound | AccessDenied) {
    <caret>when (value) {
    }
}
