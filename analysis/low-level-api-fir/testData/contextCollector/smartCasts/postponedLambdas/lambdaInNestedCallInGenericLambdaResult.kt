// ISSUE: KT-92238
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92238

class Callbacks

fun of(callback: () -> Unit): Callbacks = Callbacks()

fun <R> two(first: () -> R, second: () -> Unit) = Unit

fun takeAny(a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, so that only its postponement makes `a` unstable
    two({ of({ a = 1 }) }, { takeAny(<expr>a</expr>) })
}
