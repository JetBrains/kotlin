// ISSUE: KT-91636
// LANGUAGE: -AnnotationsInMetadata
// callable: one/foo
// MODULE: library
// MODULE_KIND: LibraryBinary
// FILE: library.kt
package one

import kotlin.reflect.KClass

class Box<T>

typealias BoxArray = Array<Box<*>>

typealias BoxMatrix = Array<Array<Box<*>>>

annotation class Anno(vararg val values: KClass<*>)

@Anno(BoxArray::class, BoxMatrix::class)
fun foo() {
}

// MODULE: main(library)
// FILE: main.kt
fun main() {
}
