// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, as `null` would make `a` nullable after the `catch` block
    takeC(try { of({ a = 1 }) } catch (e: Exception) { Callbacks() }, <expr>a</expr>)
}
