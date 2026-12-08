// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun test(takeC: (Callbacks, Any) -> Unit) {
    var a: Any?
    a = 42
    takeC(of({ a = null }), <expr>a</expr>)
}
