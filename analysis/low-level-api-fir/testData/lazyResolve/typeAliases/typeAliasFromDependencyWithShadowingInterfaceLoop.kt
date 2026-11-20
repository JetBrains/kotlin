// LANGUAGE: +RichErrors
// SKIP_WHEN_OUT_OF_CONTENT_ROOT

// MODULE: lib
// FILE: lib.kt
package p

interface C

interface I<T>

typealias A = C

// MODULE: main(lib)
// FILE: main.kt
package p

error class E

// `C` of this module shadows the interface `C` of the dependency, which the type alias of the dependency expands to
interface C : I<E | A>, A

interface En<caret>try : I<E | A>
