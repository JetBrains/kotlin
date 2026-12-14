// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92343

class Outer
typealias TA = Outer

@TA.<!UNRESOLVED_REFERENCE!>Deprecated<!>("")
fun foo() {}

@TA.<!UNRESOLVED_REFERENCE!>Target<!>(AnnotationTarget.CLASS)
annotation class Anno

class C : TA.<!UNRESOLVED_REFERENCE!>Unresolved<!>()

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, functionDeclaration, stringLiteral, typeAliasDeclaration */
