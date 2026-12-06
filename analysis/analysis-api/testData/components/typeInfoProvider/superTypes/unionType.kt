// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun test(value: String | NotFound | AccessDenied) {
    <expr>value</expr>
}
