// LANGUAGE: +LateinitVals
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
open class Base {
    open lateinit val foo: String
}

// MODULE: main(lib)
// FILE: main.kt
class Derived : Base() {
    override var foo: String = ""
        s<caret>et(value) {}
}
