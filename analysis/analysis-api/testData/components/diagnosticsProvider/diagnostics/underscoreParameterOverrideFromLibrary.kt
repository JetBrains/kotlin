// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: Lib.kt
package lib

open class Base {
    open fun underscoreParameter(`_`: Int) {}
}

// MODULE: main(lib)
// FILE: main.kt
package app

import lib.Base

class Derived : Base() {
    override fun underscoreParameter(`_`: Int) {}
}
