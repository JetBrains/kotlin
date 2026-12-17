// LANGUAGE: +ContextParameters
// IGNORE_DECLARATION_RETURN_TYPE: KT-80702
fun foo(context(a: Int)) {}

val f: Int
    context(a: Int)
    get() = 42
