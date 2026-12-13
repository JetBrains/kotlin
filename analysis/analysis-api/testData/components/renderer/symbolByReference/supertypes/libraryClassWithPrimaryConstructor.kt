// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

open class Base(val x: Int)

interface Interface

class WithPrimary(x: Int) : Base(x), Interface {
    constructor() : this(0)
}

// MODULE: main(lib)
// FILE: main.kt
fun test(value: lib.With<caret>Primary) {}
