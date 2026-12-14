class A
class B

class Holder(
    val onA: A.() -> Unit,
    // `onB` is reported as applicable to `a` of type `A`: KT-92739
    val onB: B.() -> Unit,
) {
    fun test(a: A) {
        a.<caret>
    }
}
