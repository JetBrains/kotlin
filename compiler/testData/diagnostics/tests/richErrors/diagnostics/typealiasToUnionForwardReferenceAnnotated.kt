// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann

typealias AnnAlias = Ann

// `TB` is declared after `Annotated`, so the union is resolved again during the SUPER_TYPES phase
typealias Annotated = @AnnAlias TB | E1
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, typeAliasDeclaration */
