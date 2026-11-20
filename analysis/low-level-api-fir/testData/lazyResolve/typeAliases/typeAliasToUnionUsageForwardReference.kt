// LANGUAGE: +RichErrors
error class E1
error class E2

// `TA` is declared later, so it has to be expanded on demand to classify it as a rich error component
fun f<caret>(): TA | E2 = E2()
typealias TA = E1
