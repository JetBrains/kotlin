// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-90777

annotation class Ann

enum class E1(val code: String) {<!SYNTAX!><!>
    context(<!SYNTAX!>"<!><!SYNTAX!><!SYNTAX!><!>context<!><!SYNTAX!>"<!><!SYNTAX!>)<!><!SYNTAX!>,<!>
    ;
}

enum class E2(val code: String) {
    first("first"),<!SYNTAX!><!>
    context(<!SYNTAX!>"<!><!SYNTAX!><!SYNTAX!><!>context<!><!SYNTAX!>"<!><!SYNTAX!>)<!> <!FUNCTION_DECLARATION_WITH_NO_NAME!><!SYNTAX!><!>{}<!><!SYNTAX!>,<!>
    <!SYNTAX!>last<!><!SYNTAX!>(<!><!SYNTAX!>"<!><!SYNTAX!>last<!><!SYNTAX!>"<!><!SYNTAX!>)<!><!SYNTAX!>,<!>
    ;
}

enum class E3(val code: String) {<!SYNTAX!><!>
    @Ann context(<!SYNTAX!>"<!><!SYNTAX!><!SYNTAX!><!>context<!><!SYNTAX!>"<!><!SYNTAX!>)<!><!SYNTAX!>,<!>
}

enum class E4(val code: String) {<!SYNTAX!><!>
    context(<!SYNTAX!>"<!><!SYNTAX!><!SYNTAX!><!>context<!><!SYNTAX!>"<!><!SYNTAX!>)<!>;

    fun foo() {}
}

fun test() {
    E1.<!UNRESOLVED_REFERENCE!>context<!>.code
    E2.<!UNRESOLVED_REFERENCE!>context<!>.code
    E3.<!UNRESOLVED_REFERENCE!>context<!>.code
    E4.<!UNRESOLVED_REFERENCE!>context<!>.code
}

/* GENERATED_FIR_TAGS: annotationDeclaration, enumDeclaration, enumEntry, functionDeclaration, primaryConstructor,
propertyDeclaration */
