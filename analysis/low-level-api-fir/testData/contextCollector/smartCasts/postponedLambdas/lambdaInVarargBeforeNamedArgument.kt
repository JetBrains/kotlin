// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92097

fun takeLambdas(vararg callbacks: () -> Unit, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeLambdas({ a = null }, a = <expr>a</expr>)
}
