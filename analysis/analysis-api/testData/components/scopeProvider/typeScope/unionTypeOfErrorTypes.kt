// LANGUAGE: +RichErrors
error class NotFound(val id: Int)
error object AccessDenied

fun foo(o: NotFound | AccessDenied) {
    println(<expr>o</expr>)
}
