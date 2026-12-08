// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92097

fun interface Callback {
    fun call()
}

fun take(callback: Callback, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    take({ a = null }, <expr>a</expr>)
}
