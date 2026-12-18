// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91908
// LANGUAGE: +ContextParameters

annotation class Deprecated<T>

open class Base(
    @Deprecated<context(<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>) Unit<!SYNTAX!><!>> val a: String,
    @Deprecated<context(<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>)<!SYNTAX!><!>> val b: String,
    @Deprecated<List<context(<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>) Unit<!SYNTAX!><!>>> val c: String,
    @Deprecated<<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>.<!SYNTAX!>><!><!SYNTAX!><!> val d: String,
) {
    class Nested
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, functionalType, nestedClass, nullableType,
primaryConstructor, propertyDeclaration, typeParameter, typeWithContext */
