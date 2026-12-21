// LANGUAGE: +RichErrors
class A
error class E

fun A.onA() {}
fun E.onE() {}

fun test(a: A | E) {
    a|.<caret>
}
