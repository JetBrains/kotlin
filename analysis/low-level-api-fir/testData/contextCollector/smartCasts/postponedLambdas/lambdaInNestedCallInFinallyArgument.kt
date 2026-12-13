class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The `finally` block completes `of(...)` before `takeC(...)`
    takeC(try { Callbacks() } finally { of({ a = null }) }, <expr>a</expr>)
}
