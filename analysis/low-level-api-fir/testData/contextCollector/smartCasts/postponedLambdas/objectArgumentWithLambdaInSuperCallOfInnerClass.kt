// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

open class Base(c: Callbacks, a: Any)

fun takeO(o: Any, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, as assigning `null` in a nested class makes `a` unstable also outside of it
    takeO(object { inner class Inner : Base(of({ a = 1 }), Callbacks()) }, <expr>a</expr>)
}
