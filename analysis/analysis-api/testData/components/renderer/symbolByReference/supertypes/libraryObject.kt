// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

open class Base

interface Interface

object Singleton : Base(), Interface

// MODULE: main(lib)
// FILE: main.kt
fun test(value: lib.Single<caret>ton) {}
