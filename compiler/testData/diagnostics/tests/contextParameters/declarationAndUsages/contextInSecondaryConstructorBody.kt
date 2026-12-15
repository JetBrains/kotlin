// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters
// ISSUE: KT-57163

class Ctx(val k: Int = 2)

<!SYNTAX!>context(Ctx)<!>
class LegacySyntaxOnClass(val i: Int) {
    var fromThis = 0
    var fromLabel = 0

    constructor() : this(1) {
        fromThis = this.<!UNRESOLVED_REFERENCE!>k<!>
        fromLabel = this<!UNRESOLVED_LABEL!>@Ctx<!>.k
    }
}

<!SYNTAX!>context(c: Ctx)<!>
class OnClass(val i: Int) {
    var fromParameter = 0

    constructor() : this(1) {
        fromParameter = <!UNRESOLVED_REFERENCE!>c<!>.k
    }
}

class LegacySyntaxOnConstructor(val i: Int) {
    var fromThis = 0
    var fromLabel = 0

    <!UNSUPPORTED!>context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>Ctx<!>)<!>
    constructor() : this(1) {
        fromThis = this.<!UNRESOLVED_REFERENCE!>k<!>
        fromLabel = this<!UNRESOLVED_LABEL!>@Ctx<!>.k
    }
}

class OnConstructor(val i: Int) {
    var fromParameter = 0

    <!UNSUPPORTED!>context(c: Ctx)<!>
    constructor() : this(1) {
        fromParameter = <!UNRESOLVED_REFERENCE!>c<!>.k
    }
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, integerLiteral, primaryConstructor, propertyDeclaration,
secondaryConstructor, thisExpression */
