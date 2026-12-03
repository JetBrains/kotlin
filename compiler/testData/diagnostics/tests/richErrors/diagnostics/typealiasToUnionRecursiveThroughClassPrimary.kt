// RUN_PIPELINE_TILL: FRONTEND
error class E

interface I<T>

// The loop check enters `Loop` first and reaches `C` through the primary component of `Loop`
typealias Loop = <!RECURSIVE_TYPEALIAS_EXPANSION!>C | Loop<!>

class C : I<<!RECURSIVE_TYPEALIAS_EXPANSION!>E | Loop<!>>

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
