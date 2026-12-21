class A
class B

fun A.onA() {}
fun B.onB() {}
fun Any.onAny() {}
fun A?.onNullableA() {}
val A.propertyOnA: Int get() = 0

fun test(a: A) {
    a.<caret>
}
