// callable: lib/E.DeprecatedEntry
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: E.kt
package lib

enum class E {
    @Deprecated("e", level = DeprecationLevel.ERROR)
    DeprecatedEntry,

    Regular
}

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}
