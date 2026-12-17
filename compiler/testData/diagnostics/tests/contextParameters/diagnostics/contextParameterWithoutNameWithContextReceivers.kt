// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-87288
// LANGUAGE: +ContextReceivers, -ContextParameters

class A

context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>A<!>)
fun function() {}

context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>A<!>)
val property: Int get() = 0

<!SYNTAX!>context(A)<!>
class Class

class WithConstructor {
    <!SYNTAX!>context(A)<!>
    constructor()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionDeclarationWithContext, getter, integerLiteral,
propertyDeclaration, propertyDeclarationWithContext, secondaryConstructor */
