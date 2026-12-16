// callable: one/check
// MODULE: library
// MODULE_KIND: LibraryBinary
// FILE: library.kt
@file:OptIn(ExperimentalContracts::class)

package one

import kotlin.contracts.*

context(d: Boolean)
fun Boolean.check(b: Boolean, c: Boolean): Boolean {
    contract {
        returns() implies (b != null)
        returns() implies (c is Comparable<*>)
        returns() implies (d != null)
        returns(true) implies c
        returnsParameter(this@check)
        returnsParameter(b)
    }
    return b
}

// MODULE: main(library)
// FILE: main.kt
fun main() {
}
