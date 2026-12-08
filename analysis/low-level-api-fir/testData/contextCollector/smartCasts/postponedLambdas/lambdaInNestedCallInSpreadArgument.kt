// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun ofAll(callback: () -> Unit): Array<Callbacks> = throw Exception()

fun takeAll(vararg items: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeAll(*ofAll({ a = null }), <expr>a</expr>)
}
