// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun fa<caret>il(): NotFound | AccessDenied = AccessDenied
