// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

typealias MaybeNotFound = NotFound?

fun fa<caret>il(): MaybeNotFound | AccessDenied = null
