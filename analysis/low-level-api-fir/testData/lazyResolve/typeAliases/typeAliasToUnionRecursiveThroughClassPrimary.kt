// LANGUAGE: +RichErrors
error class E

interface I<T>

// `Loop` is resolved first and reaches `C` through its primary component
typealias Lo<caret>op = C | Loop

class C : I<E | Loop>
