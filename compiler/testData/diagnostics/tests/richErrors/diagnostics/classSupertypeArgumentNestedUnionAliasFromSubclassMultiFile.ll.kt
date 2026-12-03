// LL_FIR_DIVERGENCE
// The loop check reaches `C` from `Child` and resolves its supertype argument again before `A`, so the compiler misses
// the non-error component in the nested union, while the Analysis API reports it
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: CODEGEN
// FILE: a.kt
error class E1
error class E2

interface I<T>

// The loop check reaches `C` from its subclass, before the type alias of the union in its supertype argument,
// which is declared in a later file and expands to a union with a non-error type
class Child : C()

open class C : I<<!NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE!>E1 | A<!>>

// FILE: b.kt
typealias A = Text | E2
typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
