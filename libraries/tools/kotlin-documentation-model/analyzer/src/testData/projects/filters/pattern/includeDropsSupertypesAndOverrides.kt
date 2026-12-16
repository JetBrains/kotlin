// MODULE: main
// INCLUDE: test.Child, test.Sortable
// FILE: test/Child.kt
package test
open class Base {
    open fun foo() {}
}

class Child : Base() {
    override fun foo() {}
}

class Sortable : Comparable<Sortable> {
    override fun compareTo(other: Sortable): Int = 0

    override fun toString(): String = ""
}
