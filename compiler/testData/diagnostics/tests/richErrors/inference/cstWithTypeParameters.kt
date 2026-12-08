// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

fun <T> select(a: T, b: T): T = TODO()

fun <F : String | E1, G : CharSequence? | E2> mixedBounds(f: F, g: G, s: String, e3: E3, se3: String | E3, c: Boolean) {
    val a = select(f, g)
    val b = select(f, s)
    val d = select(f, e3)
    val e = select(f, se3)
    val h = select(g, e3)
    val i = select(g, s)
    val j = select(f, f)
    val k = if (c) f else g
}

fun <K : RichError, L : E1 | E2, M : L, F : String | E1, N : F> errorBounds(k: K, l: L, m: M, n: N, f: F, e1: E1, e3: E3) {
    val a = select(k, e1)
    val b = select(l, e1)
    val c = select(l, e3)
    val d = <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>select<!>(l, m)
    val e = <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>select<!>(k, l)
    val g = select(n, e3)
    val h = select(n, f)
    val i = <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>select<!>(n, l)
    val j = <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>select<!>(f, l)
}

fun <T, U : Any, V : CharSequence> regularBounds(t: T, u: U, v: V, e1: E1, se1: String | E1, s: String) {
    val a = select(t, e1)
    val b = select(t, se1)
    val c = select(u, e1)
    val d = select(v, e1)
    val e = select(v, se1)
    val f = select(t, s)
    val g = select(t, u)
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, ifExpression, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
