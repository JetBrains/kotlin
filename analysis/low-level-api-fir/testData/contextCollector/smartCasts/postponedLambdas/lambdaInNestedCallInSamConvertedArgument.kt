// ISSUE: KT-92237
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92237

fun interface Callback {
    fun call()
}

fun make(callback: () -> Unit): () -> Unit = callback

fun takeCallback(callback: Callback, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only its postponement makes `a` unstable
    takeCallback(make({ a = 1 }), <expr>a</expr>)
}
