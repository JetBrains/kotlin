// RUN_PIPELINE_TILL: FRONTEND
// FILE: a.kt
error class E1

interface I<T>

interface Both<T1, T2>

// The union type alias is only in the type argument of an unresolved type, and is declared in a later file
class First : I<Both<String | E1, <!UNRESOLVED_REFERENCE!>Missing<!><A>>>

// FILE: b.kt
error class E2

typealias A = <!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E2 | Text<!>

typealias Text = String

/* GENERATED_FIR_TAGS: classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration, typeParameter */
