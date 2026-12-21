class A
class B

val onA: A.() -> Unit = {}
// `onB` is reported as applicable to `a` of type `A`: KT-92739
val onB: B.() -> Unit = {}
val A.propertyOfFunctionalType: () -> Unit get() = {}

fun test(a: A) {
    a.<caret>
}
