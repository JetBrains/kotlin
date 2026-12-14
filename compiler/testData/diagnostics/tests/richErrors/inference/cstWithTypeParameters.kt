// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP

error class E1
error class E2
error class E3

fun <TA> select(a: TA, b: TA): TA = TODO()

fun <FB : String | E1, GB : CharSequence? | E2> mixedBounds(f: FB, g: GB, s: String, e3: E3, se3: String | E3, c: Boolean) {
    val a = select(f, g)
    val b = select(f, s)
    val d = select(f, e3)
    val e = select(f, se3)
    val h = select(g, e3)
    val i = select(g, s)
    val j = select(f, f)
    val k = if (c) f else g
}

fun <K : RichError, L : E1 | E2, M : L, FC : String | E1, N : FC> errorBounds(k: K, l: L, m: M, n: N, f: FC, e1: E1, e3: E3) {
    val a = select(k, e1)
    val b = select(l, e1)
    val c = select(l, e3)
    val d = select(l, m)
    val e = select(k, l)
    val g = select(n, e3)
    val h = select(n, f)
    val i = select(n, l)
    val j = select(f, l)
}

fun <TD, U : Any, V : CharSequence> regularBounds(t: TD, u: U, v: V, e1: E1, se1: String | E1, s: String) {
    val a = select(t, e1)
    val b = select(t, se1)
    val c = select(u, e1)
    val d = select(v, e1)
    val e = select(v, se1)
    val f = select(t, s)
    val g = select(t, u)
}

fun <TE, GE : TE> nullableInputs(t: TE, g: GE, tn: TE?, e1: E1, ne1: E1?) {
    val a = select(t, ne1)
    val b = select(g, ne1)
    val c = select(tn, e1)
    val d = select(t, g)
    val e = select(g, e1)
    val f = select(t, select(g, ne1))
}

fun <FF : String | E1, H : FF, TF : String? | E1, GF : TF> nullableInputsWithUnionBounds(
    f: FF, h: H, hn: H?, t: TF, g: GF, gn: GF?, tu: TF? | E2, e2: E2,
) {
    val a = select(f, h)
    val b = select(f, hn)
    val c = select(t, g)
    val d = select(t, gn)
    val e = select(hn, e2)
    val i = select(g, e2)
    val j = select(t, tu)
    val k = select(f, null)
}

fun <TG> smartCastedInputs(t: TG, other: TG, e1: E1) {
    if (t is String) {
        val a = select(other, t)
        val b = select(t, e1)
    }
    if (other != null) {
        val c = select(other, e1)
        val d = select(other, t)
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, ifExpression, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
