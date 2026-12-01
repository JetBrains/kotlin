// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92097

fun takeAll(vararg items: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeAll({ a = null }, <expr>a</expr>)
}
