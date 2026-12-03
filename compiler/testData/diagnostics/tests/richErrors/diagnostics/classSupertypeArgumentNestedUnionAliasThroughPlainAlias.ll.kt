// LL_FIR_DIVERGENCE
// The compiler resolves the union in the supertype argument of `C` again before `B`, which it reaches through `A`, so it
// misses the non-error component in the nested union, while the Analysis API reports it
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: CODEGEN
error class E1
error class E2

interface I<T>

// The type alias of the union in the supertype argument expands to a type alias of a union with a non-error type
class C : I<<!NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE!>E1 | A<!>>

typealias A = B
typealias B = Text | E2
typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
