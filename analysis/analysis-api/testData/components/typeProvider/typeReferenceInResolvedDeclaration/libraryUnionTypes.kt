// IGNORE_STANDALONE
// Standalone mode doesn't provide PSI for declarations from binary libraries
// LANGUAGE: +RichErrors
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

error class Foo

error class Bar

typealias S = String
typealias Errs = Foo | Bar
typealias Res<T> = List<T> | Foo

interface TypeReferences {
    fun components(p: S | Foo): String | Foo | Bar
    fun typeArgumentInComponent(p: List<S> | Foo)
    fun nullableUnion(p: (S | Foo)?)
    fun aliasToUnion(p: Errs, q: Res<S>)
    fun <T> typeParameterComponent(p: T | Foo): Map<S, T | Foo>
}

// MODULE: main(lib)
// FILE: main.kt
import lib.TypeReferences

fun test(references: Type<caret>References) {}
