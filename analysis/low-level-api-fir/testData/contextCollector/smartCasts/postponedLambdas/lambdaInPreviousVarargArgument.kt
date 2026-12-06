fun takeAll(vararg items: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeAll({ a = null }, <expr>a</expr>)
}
