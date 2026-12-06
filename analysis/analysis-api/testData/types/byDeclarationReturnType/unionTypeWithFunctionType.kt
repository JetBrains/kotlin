// LANGUAGE: +RichErrors
error class NotFound

fun fi<caret>nd(): (() -> Unit) | NotFound = {}
