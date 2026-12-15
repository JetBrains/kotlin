// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters
// ISSUE: KT-61915

class Receiver {
    val foo: Int = 10
}

open class Base(param: Int)

<!SYNTAX!>context(Receiver)<!>
class LegacySyntaxOnClass(val param: Int = <!UNRESOLVED_REFERENCE!>foo<!>) : Base(<!UNRESOLVED_REFERENCE!>foo<!>)

<!SYNTAX!>context(r: Receiver)<!>
class OnClass(val param: Int = <!UNRESOLVED_REFERENCE!>r<!>.foo) : Base(<!UNRESOLVED_REFERENCE!>r<!>.foo)

class OnPrimaryConstructor <!UNSUPPORTED!>context(r: Receiver)<!> constructor(val param: Int = <!UNRESOLVED_REFERENCE!>r<!>.foo) : Base(<!UNRESOLVED_REFERENCE!>r<!>.foo)

class OnSecondaryConstructor : Base {
    <!UNSUPPORTED!>context(r: Receiver)<!>
    constructor(param: Int = <!UNRESOLVED_REFERENCE!>r<!>.foo) : super(<!UNRESOLVED_REFERENCE!>r<!>.foo)
}

/* GENERATED_FIR_TAGS: classDeclaration, integerLiteral, primaryConstructor, propertyDeclaration, secondaryConstructor */
