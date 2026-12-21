class A

fun A.onA() {}
fun Any.onAny() {}

fun test(x: Any) {
    if (x is A) {
        x.<caret>
    }
}
