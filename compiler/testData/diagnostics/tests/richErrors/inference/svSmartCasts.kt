// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2
error class E3

fun <U> id(x: U): U = x
fun <S> select(a: S, b: S): S = a
fun <TA> foo(x: TA | E1): TA = null!!
fun <TB : NonError?, E : RichError> split(x: TB | E, t: (TB) -> Unit, e: (E) -> Unit) {}

fun testAfterInference(c: Boolean, s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2) {
    val a = id(u1)
    if (a is E1) return
    a.length

    val b = select(s, e1)
    if (b is E1) return
    b.length

    val d = if (c) s else e1
    if (d is NonError) d.length
    if (d !is RichError) d.length

    val f = select(u1, e2)
    if (f is E1) return
    f<!UNSAFE_CALL!>.<!>length
    if (f is E2) return
    f.length
}

fun testSmartCastedArguments(u1: String | E1, u12: String | E1 | E2, n: String? | E1) {
    if (u12 !is E1) {
        val a = id(u12)
        val b = foo(u12)
        val c = select(u12, u1)
    }
    if (u12 is E1) {
        val a = id(u12)
        val b = foo(u12)
    }
    if (u12 is RichError) {
        val a = id(u12)
        val b = foo(u12)
    }
    if (u12 is NonError) {
        val a = id(u12)
        val b = foo(u12)
    }
    if (n != null) {
        val a = id(n)
        val b = foo(n)
    }
    if (n is NonError?) {
        val a = id(n)
        val b = foo(n)
    }
    if (u12 !is E1) {
        split(u12, { it.length }, { val x: E2 = it })
    }
}

fun <G : CharSequence | E1> testTypeParameter(g: G, e2: E2) {
    val a = id(g)
    val b = foo(g)
    val c = select(g, e2)
    if (g is NonError) {
        val d = id(g)
        val f = foo(g)
        d.length
    }
    if (g is E1) {
        val h = id(g)
        val i = foo(g)
    }
    split(g, { it.length }, { val x: E1 = it })
}

// `x` might be `E1` when `C` is `E1`, and `A | E3` doesn't hold it:
// (A | E1 | E3) & (B | E1 | E3) & (C | E2 | E3) is A & B & C | C & E1 | E3 | A & B & E2
fun <A : RichError, B : RichError, C : RichError> testIdentity(
    x: A | E1 | E3, y: B | E1 | E3, z: C | E2 | E3, e3: E3,
): A | E3 {
    if (x === y && x === z) return <!RETURN_TYPE_MISMATCH!>x<!>
    return e3
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, functionDeclaration, functionalType,
ifExpression, intersectionType, isExpression, lambdaLiteral, localProperty, nullableType, propertyDeclaration, smartcast,
typeConstraint, typeParameter */
