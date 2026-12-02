// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: E.kt
package lib

enum class E {
    @Deprecated(level = DeprecationLevel.WARNING, message = "")
    Warning,
    @Deprecated(level = DeprecationLevel.ERROR, message = "")
    Error,
    @Deprecated(level = DeprecationLevel.HIDDEN, message = "")
    Hidden,
    Regular
}

// MODULE: dep(lib)
// FILE: usage.kt
package usage

import lib.*

fun usage() {
    val _ = E.Warning
    val _ = E.Error
    val _ = E.Hidden
    val _ = E.Regular
}
