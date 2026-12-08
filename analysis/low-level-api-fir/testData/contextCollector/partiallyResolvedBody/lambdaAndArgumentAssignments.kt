// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92483

fun takeInt(i: Int) = Unit

fun <T> wrap(f: (T) -> Unit): T = null!!

fun consume(m: Int, n: Int) = Unit

fun test(flag: Boolean) {
    var a: Any?
    consume(wrap { a = "str" }, if (flag) { a = 1; 0 } else 0)
    a = 42
    takeInt(<expr>a</expr>)
    Unit
}
