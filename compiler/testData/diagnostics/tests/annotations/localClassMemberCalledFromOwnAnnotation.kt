// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92882

@Target(AnnotationTarget.TYPE)
annotation class Ann(val i: Int)

fun memberOfLocalClass() {
    class Local {
        fun foo(x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) Int = x
    }
}

fun memberOfAnonymousObject() {
    object {
        fun foo(x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) Int = x
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, anonymousObjectExpression, classDeclaration, functionDeclaration,
integerLiteral, localClass, primaryConstructor, propertyDeclaration */
