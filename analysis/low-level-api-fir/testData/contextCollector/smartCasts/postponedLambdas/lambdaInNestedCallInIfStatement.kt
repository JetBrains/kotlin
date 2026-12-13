// ISSUE: KT-92098
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92098

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeInt(i: Int) = Unit

inline fun block(body: () -> Unit) = body()

fun test(flag: Boolean) {
    var a: Any?
    block {
        a = 42
        if (flag) of({ a = 1 }) else Callbacks()
        takeInt(<expr>a</expr>)
    }
}
