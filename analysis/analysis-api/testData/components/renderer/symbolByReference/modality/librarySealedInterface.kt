// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

sealed interface Shape {
    fun area(): Double

    sealed interface Polygon : Shape

    interface Round : Shape
}

// MODULE: main(lib)
// FILE: main.kt
fun test(shape: lib.Sha<caret>pe) {}
