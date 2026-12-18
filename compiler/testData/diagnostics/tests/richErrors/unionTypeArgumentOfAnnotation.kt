// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-91908

annotation class Deprecated<T>

open class Base(
    @Deprecated<String | NestedError> val a: String,
    @Deprecated<List<String | NestedError>> val b: String,
) {
    error class NestedError
}

class Derived(
    @Deprecated<String | NestedError> val c: String,
) : Base("", "")

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, nestedClass, nullableType, primaryConstructor,
propertyDeclaration, stringLiteral, typeParameter */
