// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno

error class NotFound
error object AccessDenied

fun fa<caret>il(): @Anno Nothing | NotFound | AccessDenied = AccessDenied
