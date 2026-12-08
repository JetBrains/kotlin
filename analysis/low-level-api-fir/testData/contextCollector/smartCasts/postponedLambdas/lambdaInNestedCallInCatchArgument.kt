// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeC(try { Callbacks() } catch (e: Exception) { of({ a = null }) }, <expr>a</expr>)
}
