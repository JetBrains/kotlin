// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun fi<caret>nd(): String | NotFound | AccessDenied = ""
