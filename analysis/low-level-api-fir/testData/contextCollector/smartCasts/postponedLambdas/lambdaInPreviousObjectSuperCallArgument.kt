// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92097

class Callbacks

open class Base(callback: () -> Unit, a: Any)

fun test() {
    var a: Any?
    a = 42
    // The lambda assigns `1`, as assigning `null` in an anonymous object makes `a` unstable in all of it
    object : Base({ a = 1 }, <expr>a</expr>) {}
}
