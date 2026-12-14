// RUN_PIPELINE_TILL: FRONTEND
// FILE: a.kt
error class E1

interface I<T>

// `ArgTa` is declared in a later file
class C : I<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | ArgTa<!>>

typealias Parent<T> = I<T>

// `ArgTa2` is declared in a later file and comes only in the arguments of `Parent`
class C2 : Parent<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | ArgTa2<!>>

fun f(i: I<String | E1>) {}

fun test(c: C) {
    f(<!ARGUMENT_TYPE_MISMATCH!>c<!>)
}

// FILE: b.kt
typealias ArgTa = String
typealias ArgTa2 = String

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
