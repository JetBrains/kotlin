class A

fun A.onA() {}
fun A?.onNullableA() {}
fun <T> T.onAnything() {}

fun test(a: A?) {
    a?.<caret>
}
