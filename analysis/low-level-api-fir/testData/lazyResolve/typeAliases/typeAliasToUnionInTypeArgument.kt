// LANGUAGE: +RichErrors
error class E1
error class E2

// The union sits inside a type argument, so its components are resolved again when the loop check expands `TA`
typealias Resolve<caret>Me = List<TA | E2>
typealias TA = E1
