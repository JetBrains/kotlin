@Target(AnnotationTarget.TYPE)
annotation class Anno

interface I
interface J

class Box<T> {
    fun get(): T = null!!
}

fun foo(box: Box<String>, i: I, j: J) {
    b<caret_box>ox.toString()
    <caret_i>i.toString()
    <caret_j>j.toString()
}
