// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// SUPPRESS_NO_TYPE_ALIAS_EXPANSION_MODE: without alias expansion, the annotation alias is not reported
// FILE: a.kt
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann

// `AnnAlias` and `TB` are declared in a later file, so the union is resolved again during the SUPER_TYPES phase
// before `AnnAlias` is
typealias Annotated = <!WRONG_ANNOTATION_TARGET!>@<!NOT_AN_ANNOTATION_CLASS!>AnnAlias<!><!> TB | E1

// FILE: b.kt
typealias AnnAlias = Ann
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, typeAliasDeclaration */
