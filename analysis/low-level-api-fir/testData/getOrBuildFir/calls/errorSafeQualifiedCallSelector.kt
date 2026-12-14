// LANGUAGE: +RichErrors
error class E

class A {
    val y = 0
    fun y(a: Int) {}
}

fun x(a: A | E) {
    a|.<expr>y(1)</expr>
}
