fun takeInt(i: Int) = Unit

fun consume(f: () -> Unit) = Unit

fun test() {
    var a: Any?
    a = 42
    // 'a' is unstable in the lambda because of the assignment after it
    consume { takeInt(<expr>a</expr>) }
    a = "str"
}
