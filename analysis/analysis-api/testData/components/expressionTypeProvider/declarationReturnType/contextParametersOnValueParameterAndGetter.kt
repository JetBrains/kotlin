// LANGUAGE: +ContextParameters
fun foo(context(a: Int)) {}

val f: Int
    context(a: Int)
    get() = 42
