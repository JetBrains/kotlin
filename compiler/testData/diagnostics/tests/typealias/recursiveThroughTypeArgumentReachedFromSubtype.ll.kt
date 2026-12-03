// LL_FIR_DIVERGENCE
// The compiler overflows the stack, while the Analysis API reports the recursive expansion
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
interface Box<T>

// The loop check reaches the type alias through inheritance before the type alias itself
interface Child : Base

interface Base : A

typealias A = <!RECURSIVE_TYPEALIAS_EXPANSION!>Box<A><!>

/* GENERATED_FIR_TAGS: interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
