class A

fun A.onA() {}
fun A?.onNullableA() {}

fun test(a: A?) {
    a?.<caret>
}
