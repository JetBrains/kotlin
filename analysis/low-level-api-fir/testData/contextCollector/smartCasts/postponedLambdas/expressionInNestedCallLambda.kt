// ISSUE: KT-92236
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92236
// WITH_STDLIB

fun takeList(list: List<Int>) = Unit

fun takeAny(a: Any) = Unit

fun test() {
    var a: Any?
    // The compiler treats the assignment in the same lambda as one in a concurrent lambda
    takeList(buildList {
        a = 42
        takeAny(<expr>a</expr>)
    })
}
