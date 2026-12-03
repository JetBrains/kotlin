// LL_FIR_DIVERGENCE
// The compiler resolves the union in the supertype argument of `C` again before it resolves `A` again, so it misses the
// non-error component in the nested union, while the Analysis API reports it
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: CODEGEN
// FILE: a.kt
error class E1
error class E2

interface I<T>

// The type alias of the union in the supertype argument is declared in a later file and expands to a union with a non-error type
class C : I<<!NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE!>E1 | A<!>>

// FILE: b.kt
typealias A = Text | E2
typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
