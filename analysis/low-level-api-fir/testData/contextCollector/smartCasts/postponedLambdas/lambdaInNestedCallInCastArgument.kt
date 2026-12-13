class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The cast completes `of(...)` before `takeC(...)`
    takeC(of({ a = null }) as Callbacks, <expr>a</expr>)
}
