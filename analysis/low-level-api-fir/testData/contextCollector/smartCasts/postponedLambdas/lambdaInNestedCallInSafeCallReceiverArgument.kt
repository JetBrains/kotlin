class Callbacks

inline fun ofOrNull(callback: () -> Unit): Callbacks? = null

fun Callbacks.self(): Callbacks = this

fun takeN(c: Callbacks?, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The safe call completes its receiver `ofOrNull(...)` before `takeN(...)`
    takeN(ofOrNull({ a = null })?.self(), <expr>a</expr>)
}
