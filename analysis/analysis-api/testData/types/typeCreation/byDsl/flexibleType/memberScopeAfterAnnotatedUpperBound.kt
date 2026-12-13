@Target(AnnotationTarget.TYPE)
annotation class Anno

class Box<T> {
    fun get(): T = null!!
}

fun foo(box: Box<String>, string: String) {
    b<caret_box>ox.toString()
    s<caret_string>tring.length
}
