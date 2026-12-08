// WITH_STDLIB
// INTERRUPT_AT: 1
// RENDER_DIAGNOSTICS

fun test(foo: broken.lib.Foo) {
    var x: Int
    run { x = 1 }
    <expr>consume(0)</expr>
    <expr_1>consume(foo.result)</expr_1>
    <expr_2>consume(x)</expr_2>
}

fun consume(n: Any) {}
