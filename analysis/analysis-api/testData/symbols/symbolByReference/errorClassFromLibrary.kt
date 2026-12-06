// LANGUAGE: +RichErrors
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
error class NotFound(val id: Int)

// MODULE: main(lib)
// FILE: main.kt
fun usage(): Not<caret>Found = NotFound(1)
