// RUN_PIPELINE_TILL: FRONTEND
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

interface I<T>

// The type alias refers to itself in the type argument of its type annotation, and the loop check enters it first
typealias A = <!RECURSIVE_TYPEALIAS_EXPANSION!>@Tag<A | E> String<!>

class C : I<A | E>

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
