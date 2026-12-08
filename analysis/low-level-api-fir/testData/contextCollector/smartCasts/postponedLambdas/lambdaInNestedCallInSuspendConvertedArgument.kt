// ISSUE: KT-92237
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92237

fun make(callback: () -> Unit): () -> Unit = callback

fun takeSuspend(callback: suspend () -> Unit, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only its postponement makes `a` unstable
    takeSuspend(make({ a = 1 }), <expr>a</expr>)
}
