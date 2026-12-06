// LANGUAGE: +RichErrors
error class NotFound

fun find(id: Int): String | NotFound = NotFound()

val (String | NotFound).length: Int get() = 0
