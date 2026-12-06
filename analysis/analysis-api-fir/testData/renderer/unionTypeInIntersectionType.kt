// LANGUAGE: +RichErrors
error class NotFound

fun intersection(x: String | NotFound) {
    if (x is RichError) {
        val intersectionResult = x
    }
}
