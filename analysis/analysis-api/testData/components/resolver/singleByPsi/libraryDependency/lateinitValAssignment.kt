// LANGUAGE: +LateinitVals
// MODULE: library
// MODULE_KIND: LibraryBinary
// FILE: Foo.kt
package library

class Foo {
    lateinit val name: String
}

// MODULE: main(library)
// FILE: main.kt
package test

import library.Foo

fun usage(foo: Foo) {
    <expr>foo.name = "main"</expr>
}
