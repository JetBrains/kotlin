// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test(c: Callbacks?) {
    var a: Any?
    a = 42
    takeC(c ?: of({ a = null }), <expr>a</expr>)
}
