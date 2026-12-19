// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-91908

annotation class Deprecated<T>

open class Base(
    @Deprecated<() -> Nested> val a: String,
    @Deprecated<(Nested) -> Unit> val b: String,
    @Deprecated<Nested.() -> Unit> val c: String,
    @Deprecated<context(Nested) () -> Unit> val d: String,
    @Deprecated<List<() -> Nested>> val e: String,
) {
    class Nested
}

class Derived(
    @Deprecated<() -> Nested> val f: String,
    @Deprecated<List<() -> Nested>> val g: String,
) : Base("", "", "", "", "")

class Generic<T>(
    @Deprecated<T & Any> val h: String,
)

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, functionalType, nestedClass, nullableType,
primaryConstructor, propertyDeclaration, stringLiteral, typeParameter, typeWithExtension */
