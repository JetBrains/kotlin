// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun test(value: Boolean | NotFound | AccessDenied) {
    <caret>when (value) {
        is NotFound -> {}
    }
}
