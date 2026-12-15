// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-92511
error class E1
error class E2

fun <T : NonError?> notNullAssertion(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <T : CharSequence?> otherBound(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <T> unbounded(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <S : NonError?, T : S> transitiveBound(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <T : NonError?> markedNullable(x: T? | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <T : NonError?> severalErrors(x: T | E1 | E2): T & Any | E1 | E2 = <!RETURN_TYPE_MISMATCH!>x!!<!>
fun <T : NonError?> (T | E1).receiver(): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>this!!<!>

fun <T : NonError?> elvisReturn(x: T | E1): T & Any | E1 {
    val y = x ?: return E1()
    return <!RETURN_TYPE_MISMATCH!>y<!>
}
fun <T : NonError?> elvisThrow(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x ?: throw Exception()<!>
fun <T : NonError?> elvisError(x: T | E1): T & Any | E1 = <!RETURN_TYPE_MISMATCH!>x ?: E1()<!>

fun <K> definitelyNonNull(k: K): K & Any = k!!
fun <T : NonError?> substituted(x: T | E1) {
    val y = definitelyNonNull(x)
    val z: T & Any | E1 = <!INITIALIZER_TYPE_MISMATCH!>y<!>
}

fun <T : NonError?> inferred(x: T | E1) = x!!
fun inferredUsage(x: String?): String | E1 = <!RETURN_TYPE_MISMATCH!>inferred<String?>(x)<!>

fun expressionTypes(x: String? | E1) {
    <!DEBUG_INFO_EXPRESSION_TYPE("kotlin.String | E1")!>x!!<!>
}
fun <T : NonError?> genericExpressionType(x: T | E1) {
    <!DEBUG_INFO_EXPRESSION_TYPE("T | E1")!>x!!<!>
}

// These don't need a definitely non-null type
fun nullableClass(x: String? | E1): String | E1 = x!!
fun nullableError(x: E1? | E2): E1 | E2 = x!!
fun <T : NonError> nonNullBoundMarkedNullable(x: T? | E1): T | E1 = x!!
fun <T : NonError> nonNullBound(x: T | E1): T | E1 = x<!UNNECESSARY_NOT_NULL_ASSERTION!>!!<!>
fun <T : NonError> substitutedNonNullBound(x: T | E1): T | E1 = definitelyNonNull(x)
fun <T : NonError?> toWiderType(x: T | E1): T | E1 = x!!

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, dnnType, elvisExpression, funWithExtensionReceiver,
functionDeclaration, localProperty, nullableType, propertyDeclaration, thisExpression, typeConstraint, typeParameter */
