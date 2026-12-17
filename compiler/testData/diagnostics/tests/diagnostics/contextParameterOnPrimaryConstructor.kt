// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters

annotation class Anno(val value: String)

class Clazz
@Anno("str")
<!SYNTAX!>context(c:Clazz)<!><!SYNTAX!><!>{}

class Another @Anno("str") <!SYNTAX!>context(c:Another)<!> constructor(i: Int)

<!SYNTAX!>context(_: Clazz)<!>
class OneMore @Anno("str") <!SYNTAX!>context(c:Unresolved)<!> constructor(s: String)

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
