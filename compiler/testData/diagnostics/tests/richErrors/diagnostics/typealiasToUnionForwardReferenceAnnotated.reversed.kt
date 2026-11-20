// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann

typealias AnnAlias = Ann

// `TB` is declared after `Annotated`, so the union is resolved again during the SUPER_TYPES phase
typealias Annotated = <!WRONG_ANNOTATION_TARGET!>@<!NOT_AN_ANNOTATION_CLASS!>AnnAlias<!><!> TB | E1
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, typeAliasDeclaration */
