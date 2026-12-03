// LANGUAGE: +RichErrors
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann(val values: Array<String>)

// `TB` is declared later, so the union is resolved again during the SUPER_TYPES phase
typealias Resolve<caret>Me = @Ann(arrayOf<String>()) TB | E1
typealias TB = String
