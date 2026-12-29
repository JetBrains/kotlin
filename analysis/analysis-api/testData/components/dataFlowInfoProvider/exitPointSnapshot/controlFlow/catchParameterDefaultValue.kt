// WITH_STDLIB

fun test(): Int {
    var x = 0
    <expr>try {
        consume(x)
    } catch (e: Exception = if (x > 0) return 1 else run { x = 2; Exception() }) {
        consume(2)
    }</expr>
    return x
}

private fun consume(x: Int) {}
