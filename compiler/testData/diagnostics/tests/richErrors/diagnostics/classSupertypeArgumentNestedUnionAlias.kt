// RUN_PIPELINE_TILL: CODEGEN
error class E1
error class E2

interface I<T>

// The type alias of the union in the supertype argument is declared later and expands to a union with a non-error type
class C : I<E1 | A>

typealias A = Text | E2
typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
