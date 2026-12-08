// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeAll(vararg items: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeAll(of({ a = null }), <expr>a</expr>)
}
