// LANGUAGE: +RichErrors
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

interface I<T>

// The type alias refers to itself in the type argument of its type annotation and is resolved first
typealias <caret>A = @Tag<A | E> String

class C : I<A | E>
