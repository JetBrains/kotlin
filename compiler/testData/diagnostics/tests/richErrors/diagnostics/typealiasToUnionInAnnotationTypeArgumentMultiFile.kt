// RUN_PIPELINE_TILL: CODEGEN
// FILE: a.kt
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// `TB2` is declared in a later file and used nowhere else
typealias T2 = @Tag<E1 | TB2> Int | E1

typealias TagAlias<T> = Tag<T>

// `TB3` is declared in a later file and comes only in the arguments of `TagAlias`
typealias T3 = @TagAlias<E1 | TB3> Int | E1

// FILE: b.kt
typealias TB2 = String
typealias TB3 = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, nullableType, typeAliasDeclaration, typeParameter */
