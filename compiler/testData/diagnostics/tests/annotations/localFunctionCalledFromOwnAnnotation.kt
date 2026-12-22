// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92882
// WITH_STDLIB
// LANGUAGE: +ContextParameters

@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.TYPE, AnnotationTarget.FUNCTION, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.TYPE_PARAMETER)
annotation class Ann(val i: Int)

fun onReturnType() {
    fun foo(x: Int): @Ann(foo(1)) Int = x
}

fun onTypeArgument() {
    fun foo(x: Int): List<@Ann(foo(1).size) Int> = listOf(x)
}

fun onFunction() {
    @Ann(foo(1)) fun foo(x: Int): Int = x
}

fun onFunctionWithImplicitReturnType() {
    @Ann(foo(1)) fun foo(x: Int) = x
}

fun onParameter() {
    fun foo(@Ann(foo(1)) x: Int): Int = x
}

fun onParameterType() {
    fun foo(x: @Ann(foo(1)) Int): Int = x
}

fun onReceiverType() {
    fun (@Ann(1.foo()) Int).foo(): Int = this
}

fun onContextParameterType() {
    context(c: @Ann(with("") { foo() }) String)
    fun foo(): Int = 1
}

fun onTypeParameter() {
    fun <@Ann(foo<Int>(1)) T : Any> foo(x: Int): Int = x
}

fun onBound() {
    fun <T : @Ann(foo<Int>(1)) Any> foo(x: Int): Int = x
}

fun withContextParameter() {
    context(c: String)
    fun foo(): @Ann(with("") { foo() }) Int = 1
}

fun withBound() {
    fun <T : Any> foo(): @Ann(foo<Int>()) Int = 1
}

fun withDefinitelyNonNullType() {
    fun <T> foo(x: T & Any): @Ann(foo<Int?>(1)) Int = 1
}

fun withVararg() {
    fun foo(vararg x: Int): @Ann(foo(1, 2)) Int = 1
}

fun withNamedVararg() {
    fun foo(vararg x: Int): @Ann(foo(x = intArrayOf(1, 2))) Int = 1
}

fun withFunctionType() {
    fun foo(f: () -> Int): @Ann(foo { 1 }) Int = f()
}

fun withUnresolvedType() {
    fun foo(x: Unresolved): @Ann(foo(1)) Int = 1
}

fun withWrongArgument() {
    fun foo(x: Int): @Ann(foo("")) Int = x
}

fun otherOverload() {
    fun foo(s: String): Int = 0
    fun foo(x: Int): @Ann(foo("a")) Int = x
}
