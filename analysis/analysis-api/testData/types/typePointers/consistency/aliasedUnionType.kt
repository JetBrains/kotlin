// LANGUAGE: +RichErrors
error class NotFound

typealias Result<T> = List<T> | NotFound

fun test(value: <expr>Result<String></expr>) {}
