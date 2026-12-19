// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92483

fun takeInt(i: Int) {}

fun <T> wrap(f: (T) -> Unit): T = null!!

fun consume(m: Int, n: Int) {}

inline fun consumeInPlace(m: Int, f: () -> Unit) {}

fun testLaterArgument(flag: Boolean) {
    var a: Any?
    consume(wrap { a = "str" }, if (flag) { a = 1; 0 } else 0)
    a = 42
    takeInt(<!SMARTCAST_IMPOSSIBLE!>a<!>)
}

fun testInPlaceLambda() {
    var a: Any?
    consumeInPlace(wrap { a = "str" }) { a = 1 }
    a = 42
    takeInt(<!SMARTCAST_IMPOSSIBLE!>a<!>)
}

/* GENERATED_FIR_TAGS: assignment, checkNotNullCall, functionDeclaration, functionalType, ifExpression, integerLiteral,
lambdaLiteral, localProperty, nullableType, propertyDeclaration, smartcast, stringLiteral, typeParameter */
