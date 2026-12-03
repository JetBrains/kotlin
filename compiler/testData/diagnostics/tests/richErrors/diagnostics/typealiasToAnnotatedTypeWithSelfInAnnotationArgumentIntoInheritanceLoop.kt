// RUN_PIPELINE_TILL: FRONTEND
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// The type alias refers to itself in its type annotation, and its expansion closes an inheritance cycle
typealias B = <!RECURSIVE_TYPEALIAS_EXPANSION!>@Tag<B | E> C<!>

interface C : <!CYCLIC_INHERITANCE_HIERARCHY!>B<!>

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
