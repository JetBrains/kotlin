class A
class B

class Scope {
    fun A.memberOnA() {}
    fun B.memberOnB() {}
}

fun Scope.test(a: A) {
    a.<caret>
}
