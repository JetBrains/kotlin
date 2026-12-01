// ISSUE: KT-92236
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92236

class Box<T>

fun <T> makeBox(block: (T) -> Unit): Box<T> = Box()

fun takeBox(box: Box<String>) = Unit

fun takeAny(a: Any) = Unit

fun test() {
    var a: Any?
    // The compiler treats the assignment in the same lambda as one in a concurrent lambda
    takeBox(makeBox { x ->
        a = 42
        takeAny(<expr>a</expr>)
    })
}
