// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92882

annotation class Ann(val s: String)

@Ann(::topLevel.name) fun topLevel(x: Int): Int = x

class C {
    @Ann(C::member.name) fun member(x: Int): Int = x
}

/* GENERATED_FIR_TAGS: annotationDeclaration, callableReference, classDeclaration, functionDeclaration,
primaryConstructor, propertyDeclaration */
