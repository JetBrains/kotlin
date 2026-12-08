// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun Callbacks.add(callback: () -> Unit): Callbacks = this

fun takeN(c: Callbacks?, a: Any) = Unit

fun test(c: Callbacks?) {
    var a: Any?
    a = 42
    takeN(c?.add({ a = null }), <expr>a</expr>)
}
