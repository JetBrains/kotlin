// LANGUAGE: +RichErrors

inline fun f(g: (List<Int | RichError>?) -> String = { "OK" }) = g(null)

fun box() = f()
