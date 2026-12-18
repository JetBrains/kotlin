// LL_FIR_DIVERGENCE
//   KT-91908: the false UNRESOLVED_REFERENCE is reported for each declaration sharing the annotation, which LL has fewer of
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91908

annotation class Deprecated<T>

open class Base(
    @Deprecated<String | <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedError<!>> val a: String,
    @Deprecated<List<String | <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedError<!>>> val b: String,
) {
    error class NestedError
}

class Derived(
    @Deprecated<String | <!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedError<!>> val c: String,
) : Base("", "")

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, nestedClass, nullableType, primaryConstructor,
propertyDeclaration, stringLiteral, typeParameter */
