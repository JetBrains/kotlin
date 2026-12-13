// INTERRUPT_AT: 1

fun test(foo: broken.lib.Foo) {
    var a: Any?
    later { a = 1 }
    a = 42
    <expr>a</expr>
    // 'a' is stable, as the lambda with a 'String' assignment comes after
    takeInt(a)
    later { a = "str" }
    <expr_1>consume(foo.result)</expr_1>
    <expr_2>consume(1)</expr_2>
}

fun consume(n: Int) {}

fun takeInt(i: Int) {}

fun later(f: () -> Unit) {}
