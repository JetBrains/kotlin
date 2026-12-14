// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +ContextParameters +ExplicitContextArguments
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88537

interface I {
    context(_: String)
    fun unnamedInBase()

    context(s: String)
    fun unnamedInOverride()
}

class C : I {
    context(<!PARAMETER_NAME_CHANGED_ON_OVERRIDE!>s<!>: String)
    override fun unnamedInBase() {}

    context(<!PARAMETER_NAME_CHANGED_ON_OVERRIDE!>_<!>: String)
    override fun unnamedInOverride() {}
}

interface A {
    context(_: String)
    fun foo()
}

interface B {
    context(s: String)
    fun foo()
}

<!DIFFERENT_NAMES_FOR_THE_SAME_PARAMETER_IN_SUPERTYPES!>interface AB<!> : A, B

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionDeclarationWithContext, interfaceDeclaration */
