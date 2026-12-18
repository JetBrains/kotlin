// LL_FIR_DIVERGENCE
//   KT-91908: the false UNRESOLVED_REFERENCE is reported for each declaration sharing the annotation, which LL has fewer of
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91908

annotation class Deprecated<T>

open class Base(
    @Deprecated<() -> <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>> val a: String,
    @Deprecated<(<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>) -> Unit> val b: String,
    @Deprecated<<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>.() -> Unit> val c: String,
    @Deprecated<context(<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>) () -> Unit> val d: String,
    @Deprecated<List<() -> <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>>> val e: String,
) {
    class Nested
}

class Derived(
    @Deprecated<() -> <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>> val f: String,
    @Deprecated<List<() -> <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>Nested<!>>> val g: String,
) : Base("", "", "", "", "")

class Generic<T>(
    @Deprecated<<!INCORRECT_LEFT_COMPONENT_OF_INTERSECTION, INCORRECT_LEFT_COMPONENT_OF_INTERSECTION, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>T<!> & Any> val h: String,
)

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, functionalType, nestedClass, nullableType,
primaryConstructor, propertyDeclaration, stringLiteral, typeParameter, typeWithExtension */
