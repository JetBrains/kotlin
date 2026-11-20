// RUN_PIPELINE_TILL: FRONTEND
error class E

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

interface Root

// The loop check reaches `B` from `Use` through the type argument of its type annotation before the inheritance cycle of `C` and `B`
typealias B = @Tag<Use> C

typealias Use = @Tag<B | E> Root

interface C : B

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nullableType, typeAliasDeclaration,
typeParameter */
