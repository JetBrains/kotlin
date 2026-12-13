// LANGUAGE: +CompanionBlocks -JvmLoadAnnotationsOnAnnotationProperties
// ISSUE: KT-22463
// RUN_PIPELINE_TILL: FRONTEND

// MODULE: lib
annotation class A(val value: String = "") {
    companion {
        @Deprecated("", level = DeprecationLevel.ERROR)
        const val CONST = ""
    }
}

// MODULE: test(lib)
fun test(): String = A.<!DEPRECATION_ERROR!>CONST<!>

@A(A.<!DEPRECATION_ERROR!>CONST<!>)
fun annotated() {}

/* GENERATED_FIR_TAGS: annotationDeclaration, functionDeclaration, primaryConstructor, propertyDeclaration,
stringLiteral */
