// LANGUAGE: +RichErrors
// SKIP_WHEN_OUT_OF_CONTENT_ROOT

// MODULE: lib
// FILE: lib.kt
package p

interface I<T>

error class E

typealias A = String | E

// MODULE: main(lib)
// FILE: main.kt
package p

error class UseError

// `E` of this module shadows the error class `E` of the dependency
class E : I<A | UseError>

class En<caret>try : I<A | UseError>
