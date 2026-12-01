// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

open class Base(c: Callbacks, a: Any)

fun takeO(o: Any, a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    takeO(object : Base(of({ a = null }), Callbacks()) {}, <expr>a</expr>)
}
