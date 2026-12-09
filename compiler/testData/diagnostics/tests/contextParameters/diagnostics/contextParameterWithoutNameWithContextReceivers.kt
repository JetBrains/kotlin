// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-87288
// LANGUAGE: +ContextReceivers, -ContextParameters

class A

context(A)
fun function() {}

context(A)
val property: Int get() = 0

context(A)
class Class

class WithConstructor {
    context(A)
    constructor()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionDeclarationWithContext, getter, integerLiteral,
propertyDeclaration, propertyDeclarationWithContext, secondaryConstructor */
