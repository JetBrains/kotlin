// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

fun interface Callback {
    fun call()
}

fun of(callback: Callback): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only its postponement makes `a` unstable
    takeC(of({ a = 1 }), <expr>a</expr>)
}
