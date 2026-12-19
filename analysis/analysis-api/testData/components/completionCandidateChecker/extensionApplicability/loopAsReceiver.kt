class A

fun A.onA() {}
fun Unit.onUnit() {}

fun A.test() {
    // The FIR of a loop is not an expression, so the checker drops the loop as an explicit receiver
    while (false) {}.<caret>
}
