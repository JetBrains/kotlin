// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-92509

// MODULE: lib
error class NotFound
error object AccessDenied

fun produce(): NotFound | AccessDenied = AccessDenied
fun produceWithNothing(): Nothing | NotFound | AccessDenied = AccessDenied

class Box<T : NonError?>(val value: T | NotFound | AccessDenied)

// MODULE: main(lib)
typealias NothingAlias = Nothing

sealed interface WithoutInheritors

fun onlyErrors(x: NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun onlyErrorsFromLibrary(): Int = <!NO_ELSE_IN_WHEN!>when<!> (produce()) {
}

fun explicitNothing(x: Nothing | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun explicitNothingFromLibrary(): Int = <!NO_ELSE_IN_WHEN!>when<!> (produceWithNothing()) {
}

fun aliasToNothing(x: NothingAlias | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun substitutedNothing(x: Box<Nothing>): Int = <!NO_ELSE_IN_WHEN!>when<!> (x.value) {
}

fun nullableNothing(x: Nothing? | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun <T : <!FINAL_UPPER_BOUND!>Nothing<!>> typeParameterBoundedByNothing(x: T | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun sealedWithoutInheritors(x: WithoutInheritors | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
}

fun explicitNothingOneBranch(x: Nothing | NotFound | AccessDenied): Int = <!NO_ELSE_IN_WHEN!>when<!> (x) {
    is NotFound -> 1
}

fun explicitNothingExhaustive(x: Nothing | NotFound | AccessDenied): Int = when (x) {
    is NotFound -> 1
    AccessDenied -> 2
}

fun <T : <!FINAL_UPPER_BOUND!>Nothing<!>> typeParameterBoundedByNothingExhaustive(x: T | NotFound | AccessDenied): Int = when (x) {
    is NotFound -> 1
    AccessDenied -> 2
}

fun substitutedNothingExhaustive(x: Box<Nothing>): Int = when (x.value) {
    is NotFound -> 1
    AccessDenied -> 2
}

/* GENERATED_FIR_TAGS: classDeclaration, equalityExpression, functionDeclaration, integerLiteral, interfaceDeclaration,
isExpression, nullableType, objectDeclaration, primaryConstructor, propertyDeclaration, sealed, smartcast,
typeAliasDeclaration, typeConstraint, typeParameter, whenExpression, whenWithSubject */
