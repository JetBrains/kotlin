// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92882

@Target(AnnotationTarget.TYPE, AnnotationTarget.FUNCTION, AnnotationTarget.VALUE_PARAMETER)
annotation class Ann(val s: String)

fun onReturnType() {
    fun foo(x: Int): @Ann(::foo.name) Int = x
}

fun onFunction() {
    @Ann(::foo.name) fun foo(x: Int): Int = x
}

fun onParameter() {
    fun foo(@Ann(::foo.name) x: Int): Int = x
}

fun onReturnTypeWithoutParameters() {
    fun foo(): @Ann(::foo.name) Int = 1
}

fun onFunctionWithoutParameters() {
    @Ann(::foo.name) fun foo(): Int = 1
}

/* GENERATED_FIR_TAGS: annotationDeclaration, callableReference, functionDeclaration, integerLiteral, localFunction,
primaryConstructor, propertyDeclaration */
