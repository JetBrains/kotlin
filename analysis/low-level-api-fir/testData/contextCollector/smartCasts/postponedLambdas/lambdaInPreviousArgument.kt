fun take(callback: () -> Unit, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    take({ a = null }, <expr>a</expr>)
}
