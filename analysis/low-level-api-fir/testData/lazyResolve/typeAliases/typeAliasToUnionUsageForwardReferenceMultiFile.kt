// LANGUAGE: +RichErrors
// SKIP_WHEN_OUT_OF_CONTENT_ROOT
// FILE: usage.kt
fun f<caret>(): TA | E2 = E2()

// FILE: declarations.kt
error class E1
error class E2

typealias TA = E1
