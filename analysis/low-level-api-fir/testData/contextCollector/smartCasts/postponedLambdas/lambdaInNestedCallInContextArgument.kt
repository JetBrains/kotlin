// LANGUAGE: +ExplicitContextArguments
// ISSUE: KT-92478
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92478

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

context(c: Callbacks, value: Any)
fun consume() = Unit

fun test() {
    var a: Any?
    a = 42
    consume(c = of({ a = null }), value = <expr>a</expr>)
}
