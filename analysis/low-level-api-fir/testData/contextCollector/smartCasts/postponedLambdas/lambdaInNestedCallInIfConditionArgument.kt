class Callbacks

inline fun isSet(callback: () -> Unit): Boolean = true

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The condition completes `isSet(...)` before `takeC(...)`
    takeC(if (isSet({ a = null })) Callbacks() else Callbacks(), <expr>a</expr>)
}
