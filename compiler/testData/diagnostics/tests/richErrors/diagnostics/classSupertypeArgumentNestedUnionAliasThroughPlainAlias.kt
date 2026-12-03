// RUN_PIPELINE_TILL: FRONTEND
error class E1
error class E2

interface I<T>

// The type alias of the union in the supertype argument expands to a type alias of a union with a non-error type
class C : I<<!NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE!>E1 | A<!>>

typealias A = B
typealias B = Text | E2
typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
