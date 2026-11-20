// LANGUAGE: +RichErrors
// SKIP_WHEN_OUT_OF_CONTENT_ROOT

// MODULE: lib
// FILE: lib.kt
package p

interface I<T>

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

error class E

// The type annotation uses the type alias while the search from the consuming module still resolves it
error class F : @Tag<E | A> RichError()

typealias A = Text | E | F

typealias Text = String

// MODULE: main(lib)
// FILE: main.kt
package p

error class UseError

// `E` of this module shadows the error class `E` of the dependency and has the type alias of the dependency as a supertype
class E : I<A | UseError>, A

class En<caret>try : I<A | UseError>
