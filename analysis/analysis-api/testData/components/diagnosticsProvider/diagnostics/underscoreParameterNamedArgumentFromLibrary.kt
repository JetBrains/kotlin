// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: Lib.kt
package lib

fun underscoreParameter(`_`: Int) {}

class UnderscoreParameter(`_`: Int)

// MODULE: main(lib)
// FILE: main.kt
package app

import lib.*

fun test() {
    underscoreParameter(`_` = 1)
    UnderscoreParameter(`_` = 1)
}
