// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun test() {
    var a: Any?
    a = 42
    class Local(c: Callbacks, a: Any) {
        // The lambda assigns `1`, as assigning `null` in a local class makes `a` unstable in all of it
        constructor() : this(of({ a = 1 }), <expr>a</expr>)
    }
}
