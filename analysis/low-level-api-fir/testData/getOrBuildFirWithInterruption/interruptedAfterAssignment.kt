// INTERRUPT_AT: 1

fun test(foo: broken.lib.Foo) {
    var a: Any?
    a = 42
    <expr>a</expr>
    a = 43
    <expr_1>consume(foo.result)</expr_1>
    // 'a' is unstable in the lambda because of the assignment after it
    later { takeInt(a) }
    <expr_2>a = "str"</expr_2>
}

fun consume(n: Int) {}

fun takeInt(i: Int) {}

fun later(f: () -> Unit) {}
