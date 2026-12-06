// LANGUAGE: +RichErrors
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
error class NotFound
error object AccessDenied

typealias Errors = NotFound | AccessDenied

fun find(id: Int | NotFound, errors: Errors): String? | NotFound | AccessDenied = null

// MODULE: main(lib)
// FILE: main.kt
fun usage() {
    fi<caret>nd(1, AccessDenied)
}
