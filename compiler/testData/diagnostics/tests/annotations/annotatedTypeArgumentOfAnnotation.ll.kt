// LL_FIR_DIVERGENCE
//   The false UNRESOLVED_REFERENCE is reported for each declaration sharing the annotation, which LL has fewer of
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91908
// TODO: KT-93000 annotations on type arguments

annotation class Deprecated<T>

open class Base(
    @Deprecated<@<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedAnn<!> String> val a: String,
    @Deprecated<List<@<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedAnn<!> String>> val b: String,
    @Deprecated<() -> @<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>NestedAnn<!> String> val c: String,
) {
    @Target(AnnotationTarget.TYPE)
    annotation class NestedAnn
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, functionalType, nestedClass, nullableType,
primaryConstructor, propertyDeclaration, typeParameter */
