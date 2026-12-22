// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92882

@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.TYPE, AnnotationTarget.FUNCTION)
annotation class Ann(val i: Int)

fun onReturnType() {
    fun foo(): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST, TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM!>foo()<!>) Int = 1
}

fun onFunction() {
    @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST, TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM!>foo()<!>) fun foo(): Int = 1
}

fun onFunctionWithImplicitReturnType() {
    @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST, TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM!>foo()<!>) fun foo() = 1
}

fun withDefaultValue() {
    fun foo(x: Int = 0): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST, TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM!>foo()<!>) Int = x
}

/* GENERATED_FIR_TAGS: annotationDeclaration, callableReference, functionDeclaration, integerLiteral, localFunction,
primaryConstructor, propertyDeclaration */
