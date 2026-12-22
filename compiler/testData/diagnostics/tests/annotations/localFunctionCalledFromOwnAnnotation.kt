// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92882
// WITH_STDLIB
// LANGUAGE: +ContextParameters

@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.TYPE, AnnotationTarget.FUNCTION, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.TYPE_PARAMETER)
annotation class Ann(val i: Int)

fun onReturnType() {
    fun foo(x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) Int = x
}

fun onTypeArgument() {
    fun foo(x: Int): List<@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1).size<!>) Int> = listOf(x)
}

fun onFunction() {
    @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) fun foo(x: Int): Int = x
}

fun onFunctionWithImplicitReturnType() {
    @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST, TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM!>foo(1)<!>) fun foo(x: Int) = x
}

fun onParameter() {
    fun foo(@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) x: Int): Int = x
}

fun onParameterType() {
    fun foo(x: @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) Int): Int = x
}

fun onReceiverType() {
    fun (@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>1.foo()<!>) Int).foo(): Int = this
}

fun onContextParameterType() {
    context(c: @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>with("") { foo() }<!>) String)
    fun foo(): Int = 1
}

fun onTypeParameter() {
    fun <@Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo<Int>(1)<!>) T : Any> foo(x: Int): Int = x
}

fun onBound() {
    fun <T : @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo<Int>(1)<!>) Any> foo(x: Int): Int = x
}

fun withContextParameter() {
    context(c: String)
    fun foo(): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>with("") { foo() }<!>) Int = 1
}

fun withBound() {
    fun <T : Any> foo(): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo<Int>()<!>) Int = 1
}

fun withDefinitelyNonNullType() {
    fun <T> foo(x: T & Any): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo<Int?>(1)<!>) Int = 1
}

fun withVararg() {
    fun foo(vararg x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1, 2)<!>) Int = 1
}

fun withNamedVararg() {
    fun foo(vararg x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(x = intArrayOf(1, 2))<!>) Int = 1
}

fun withFunctionType() {
    fun foo(f: () -> Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo { 1 }<!>) Int = f()
}

fun withUnresolvedType() {
    fun foo(x: <!UNRESOLVED_REFERENCE!>Unresolved<!>): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(1)<!>) Int = 1
}

fun withWrongArgument() {
    fun foo(x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo(<!ARGUMENT_TYPE_MISMATCH!>""<!>)<!>) Int = x
}

fun otherOverload() {
    fun foo(s: String): Int = 0
    fun foo(x: Int): @Ann(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>foo("a")<!>) Int = x
}

/* GENERATED_FIR_TAGS: annotationDeclaration, collectionLiteral, dnnType, funWithExtensionReceiver, functionDeclaration,
functionDeclarationWithContext, functionalType, integerLiteral, lambdaLiteral, localFunction, nullableType,
primaryConstructor, propertyDeclaration, stringLiteral, thisExpression, typeConstraint, typeParameter, vararg */
