class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeB(b: Boolean, a: Any) = Unit

fun test(c: Callbacks) {
    var a: Any?
    a = 42
    takeB(c == of({ a = null }), <expr>a</expr>)
}
