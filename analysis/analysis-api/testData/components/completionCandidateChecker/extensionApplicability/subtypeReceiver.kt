open class Base
class Derived : Base()

fun Base.onBase() {}
fun Derived.onDerived() {}

fun test(base: Base) {
    base.<caret>
}
