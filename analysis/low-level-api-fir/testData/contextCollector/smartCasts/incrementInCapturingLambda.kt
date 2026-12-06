// ISSUE: KT-92235
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92235

operator fun Any?.inc(): Any? = 1

fun test(): Int {
    var x: Any? = ""
    if (x !is String) return 0
    val increment = { x++ }
    increment()
    // The compiler keeps the smart cast stable, although the lambda assigns `1` to `x`
    return <expr>x</expr>.length
}
