fun takeLambdas(vararg callbacks: () -> Unit, last: () -> Unit) = Unit

fun takeInt(i: Int) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only the order of the lambdas matters
    takeLambdas({ a = 1 }) { takeInt(<expr>a</expr>) }
}
