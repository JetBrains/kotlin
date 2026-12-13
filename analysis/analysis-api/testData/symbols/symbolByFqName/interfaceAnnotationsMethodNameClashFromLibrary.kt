// callable: lib/I.X
// MODULE: lib
// MODULE_KIND: LibraryBinary
// LANGUAGE: +CompanionBlocks
// FILE: I.kt
package lib

interface I {
    @Deprecated("", level = DeprecationLevel.ERROR)
    val x: Int

    companion {
        @Deprecated("", level = DeprecationLevel.WARNING)
        const val X = 42
    }
}

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}
