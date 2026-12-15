class A
class B

fun A.onA() {}
fun B.onB() {}

fun test(a: A, flag: Boolean) {
    when {
        // Completion appends no suffix to the placeholder in a `when` branch, so the name at the caret is the callee of a call
        flag -> a.<caret>()
    }
}
