// LANGUAGE: +RichErrors
error class E

class B

fun B?.z() {}

class A {
    val y: B | E = B()
}

fun x(a: A?) {
    a?.y|.<expr>z()</expr>
}
