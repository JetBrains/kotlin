// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2

fun <T> id(x: T): T = x
fun <S> select(a: S, b: S): S = a
fun <L> myListOf(vararg xs: L): List<L> = null!!

fun testId(u: String | E1, e: E1, es: E1 | E2) {
    val a = id(u)
    val a1: String | E1 = id(u)
    val a2: String = <!INITIALIZER_TYPE_MISMATCH!>id<!>(u)

    val b = id(e)
    val b1: E1 = id(e)

    val c = id(es)
    val c1: E1 | E2 = id(es)
}

fun testSelect(s: String, i: Int, e1: E1, e2: E2, u1: String | E1, u2: Int | E2, n: String? | E1) {
    val a = select(s, e1)
    val a1: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(s, e1)

    val b = select(e1, e2)
    val b1: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(e1, e2)

    val c = select(u1, u2)
    val c1: Comparable<*> | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(u1, u2)

    val d = select(u1, s)
    val d1: String | E1 = select(u1, s)

    val f = select(n, e2)
    val f1: String? | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(n, e2)

    val g = select(u1, null)
    val g1: String? | E1 = select(u1, null)
}

fun testVararg(s: String, e1: E1, e2: E2) {
    val a = myListOf(s, e1)
    val a1: List<String | E1> = <!INITIALIZER_TYPE_MISMATCH!>myListOf<!>(s, e1)

    val b = myListOf(e1, e2, s)
    val b1: List<String | E1 | E2> = <!INITIALIZER_TYPE_MISMATCH!>myListOf<!>(e1, e2, s)
}

fun testIfAndWhen(c: Boolean, i: Int, s: String, e1: E1, e2: E2) {
    val a = if (c) s else e1
    val a1: String | E1 = if (c) s else e1

    val b = when (i) {
        0 -> s
        1 -> e1
        else -> e2
    }
    val b1: String | E1 | E2 = when (i) {
        0 -> s
        1 -> e1
        else -> e2
    }

    val d = if (c) e1 else e2
    val d1: E1 | E2 = if (c) e1 else e2
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, functionDeclaration, ifExpression,
integerLiteral, localProperty, nullableType, propertyDeclaration, typeParameter, vararg, whenExpression, whenWithSubject */
