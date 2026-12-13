// LANGUAGE: +ExplicitContextArguments
// ISSUE: KT-92470
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92470

class Callbacks

context(callback: () -> Unit)
fun of(): Callbacks = Callbacks()

fun takeC(c: Callbacks, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only its postponement makes `a` unstable
    takeC(of(callback = { a = 1 }), <expr>a</expr>)
}
