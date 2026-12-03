// LANGUAGE: +RichErrors
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann

typealias AnnAlias = Ann

// `TB` is declared later, so the union is resolved again during the SUPER_TYPES phase
typealias Resolve<caret>Me = @AnnAlias TB | E1
typealias TB = String
