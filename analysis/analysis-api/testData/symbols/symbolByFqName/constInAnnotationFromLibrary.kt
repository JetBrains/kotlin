// callable: lib/A.depr
// MODULE: lib
// MODULE_KIND: LibraryBinary
// LANGUAGE: +CompanionBlocks
// FILE: E.kt
package lib

annotation class A {
    companion {
        @Deprecated("", level = DeprecationLevel.ERROR)
        const val depr = 42
    }
}

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}
