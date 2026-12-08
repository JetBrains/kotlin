// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun ofOrNull(callback: () -> Unit): Callbacks? = null

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeC(ofOrNull({ a = null }) ?: Callbacks(), <expr>a</expr>)
}
