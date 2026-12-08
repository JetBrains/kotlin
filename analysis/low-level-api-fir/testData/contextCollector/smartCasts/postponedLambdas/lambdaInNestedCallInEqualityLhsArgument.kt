class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeB(b: Boolean, a: Any) = Unit

fun test(c: Callbacks) {
    var a: Any?
    a = 42
    // The left side of `==` completes `of(...)` before `takeB(...)`
    takeB(of({ a = null }) == c, <expr>a</expr>)
}
