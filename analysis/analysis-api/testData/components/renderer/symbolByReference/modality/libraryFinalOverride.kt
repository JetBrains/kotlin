// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

abstract class Base {
    abstract fun function()

    open fun openFunction() {}
}

open class Derived : Base() {
    final override fun function() {}

    override fun openFunction() {}
}

// MODULE: main(lib)
// FILE: main.kt
fun test(derived: lib.Deri<caret>ved) {}
