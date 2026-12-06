class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test(flag: Boolean) {
    var a: Any?
    a = 42
    // Only the last statement of a branch is completed together with `takeC(...)`
    takeC(if (flag) { of({ a = null }); Callbacks() } else Callbacks(), <expr>a</expr>)
}
