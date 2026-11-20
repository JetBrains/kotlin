// RUN_PIPELINE_TILL: FRONTEND
// FILE: a.kt
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// The type alias refers to itself in its type annotation, and its expansion closes an inheritance cycle through a later file
typealias B = <!RECURSIVE_TYPEALIAS_EXPANSION!>@Tag<B | E> C<!>

// FILE: b.kt
interface C : <!CYCLIC_INHERITANCE_HIERARCHY!>B<!>

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
