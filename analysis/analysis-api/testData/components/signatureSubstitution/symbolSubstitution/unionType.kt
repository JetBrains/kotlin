// LANGUAGE: +RichErrors
// SUBSTITUTOR: T -> kotlin.String, E -> NotFound

error class NotFound

fun <T : NonError?, E : RichError> f<caret>oo(x: T | E, y: List<T | E>): T | E | AccessDenied

error object AccessDenied
