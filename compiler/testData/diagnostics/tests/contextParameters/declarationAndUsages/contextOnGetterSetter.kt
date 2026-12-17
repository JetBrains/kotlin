// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters

class A {
    fun foo(a: String): String { return a }
}

val a: String
    <!SYNTAX!>context(c: A)<!>
    get() = ""

<!MUST_BE_INITIALIZED!>var <!REDECLARATION!>b<!>: String<!>
    get() = ""

var <!REDECLARATION!>b<!>: String
    get() = ""
    <!SYNTAX!>context(c: A)<!>
    set(value) { }

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, getter, propertyDeclaration, setter, stringLiteral */
