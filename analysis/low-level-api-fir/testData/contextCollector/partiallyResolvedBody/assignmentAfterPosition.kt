// RENDER_RESOLVED_FILE
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92279

fun takeInt(i: Int) = Unit

fun consume(f: () -> Unit) = Unit

fun test() {
    var a: Any?
    a = 42
    <expr>a</expr>
    a = 43
    // 'a' is unstable in the lambda because of the assignment after it
    consume { takeInt(a) }
    a = "str"
}
