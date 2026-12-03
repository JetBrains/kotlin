// LL_FIR_DIVERGENCE
// The loop check reaches `C` from `Child` and resolves its supertype argument again before it checks `A` for loops, so the
// compiler misses the recursive expansion there, while the Analysis API reports it
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// FILE: a.kt
error class E1
error class E2
error class E3

interface I<T>

// The loop check reaches `C` from its subclass, before the type aliases of the union in its supertype argument,
// which are declared in a later file and expand to each other
class Child : C()

open class C : I<<!RECURSIVE_TYPEALIAS_EXPANSION!>E1 | A<!>>

// FILE: b.kt
typealias A = <!RECURSIVE_TYPEALIAS_EXPANSION!>B | E2<!>
typealias B = <!RECURSIVE_TYPEALIAS_EXPANSION!>A | E3<!>

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
