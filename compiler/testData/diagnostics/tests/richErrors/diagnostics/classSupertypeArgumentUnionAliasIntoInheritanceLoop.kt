// RUN_PIPELINE_TILL: FRONTEND
error class E1

interface I<T>

// The supertype with a union comes before the supertype of the inheritance cycle, and its type alias leads into the cycle
interface C : I<A | E1>, <!CYCLIC_INHERITANCE_HIERARCHY!>B<!>

typealias A = B

interface B : <!CYCLIC_INHERITANCE_HIERARCHY!>C<!>

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
