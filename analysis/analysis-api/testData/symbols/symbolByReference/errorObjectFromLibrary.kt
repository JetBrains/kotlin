// LANGUAGE: +RichErrors
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
error object AccessDenied

// MODULE: main(lib)
// FILE: main.kt
fun usage() = Access<caret>Denied
