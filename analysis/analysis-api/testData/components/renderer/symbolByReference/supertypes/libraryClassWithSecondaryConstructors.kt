// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

open class Base(val x: Int)

interface Interface

class SecondaryOnly : Base, Interface {
    constructor() : super(0)

    constructor(x: Int) : super(x)
}

// MODULE: main(lib)
// FILE: main.kt
fun test(value: lib.Secondary<caret>Only) {}
