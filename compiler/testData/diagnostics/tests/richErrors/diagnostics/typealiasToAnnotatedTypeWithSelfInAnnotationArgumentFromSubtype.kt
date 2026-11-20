// RUN_PIPELINE_TILL: FRONTEND
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// The loop check reaches the type alias through inheritance before the type alias itself
interface Child : Base

interface Base : A

typealias A = <!RECURSIVE_TYPEALIAS_EXPANSION!>@Tag<A | E> Parent<!>

interface Parent

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
