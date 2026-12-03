// LL_FIR_DIVERGENCE
// The compiler overflows the stack while it expands `A` in the supertype argument of `C`, which the loop check reaches
// from `Child` before `A`, while the Analysis API reports the recursive expansion
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
error class E1
error class E2
error class E3

interface I<T>

// The loop check reaches `C` from its subclass, before the type aliases of the union in its supertype argument,
// which are declared later and expand to each other
class Child : C()

open class C : I<<!RECURSIVE_TYPEALIAS_EXPANSION!>E1 | A<!>>

typealias A = <!RECURSIVE_TYPEALIAS_EXPANSION!>B | E2<!>
typealias B = <!RECURSIVE_TYPEALIAS_EXPANSION!>A | E3<!>

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
