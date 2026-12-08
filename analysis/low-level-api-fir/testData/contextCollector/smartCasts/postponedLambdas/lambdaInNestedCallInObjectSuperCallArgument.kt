// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

open class Base(c: Callbacks, a: Any)

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, as assigning `null` in an anonymous object makes `a` unstable in all of it
    object : Base(of({ a = 1 }), <expr>a</expr>) {}
}
