// RUN_PIPELINE_TILL: FRONTEND
error class E1

interface I<T>

// `ArgTa` is declared later, so the union in the supertype argument is resolved again during the SUPER_TYPES phase
class C : I<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | ArgTa<!>>

fun f(i: I<String | E1>) {}

fun test(c: C) {
    f(<!ARGUMENT_TYPE_MISMATCH!>c<!>)
}

typealias ArgTa = String

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
