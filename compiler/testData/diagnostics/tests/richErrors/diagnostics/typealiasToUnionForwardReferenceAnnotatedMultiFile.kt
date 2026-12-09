// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
// FILE: a.kt
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann

// `AnnAlias` and `TB` are declared in a later file, so the union is resolved again during the SUPER_TYPES phase
// before `AnnAlias` is
typealias Annotated = @AnnAlias TB | E1

// FILE: b.kt
typealias AnnAlias = Ann
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, typeAliasDeclaration */
