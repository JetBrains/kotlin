// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

class Out<out T>

fun <E : RichError> onlyErrors(x: E): E = TODO()

fun <T : Any> notNull(x: T): T = TODO()

fun <H : E1 | E2, F : H, G : F> errorBounds(h: H, f: F, g: G, outF: Out<F>, outG: Out<G>) {
    val a: RichError = h
    val b: RichError = f
    val c: RichError = g
    val d: Any = f
    val e: Any = g
    val i: E1 | E2 = f
    val j: E1 | E2 | E3 = g
    val k: Out<RichError> = outF
    val l: Out<RichError> = outG
    val m: H = g

    onlyErrors(h)
    onlyErrors(f)
    onlyErrors(g)
    notNull(f)
    notNull(g)

    val n: NonError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val o: E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val p: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
}

fun <H : E1 | E2, F : H?, G : F> nullableErrorBounds(f: F, g: G, fn: F?) {
    val a: RichError? = f
    val b: RichError? = g
    val c: RichError? = fn
    val d: Any? = g

    val i: RichError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val j: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val k: Any = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    if (g != null) {
        val l: RichError = g
        val m: Any = g
    }
}

fun <H : String | E1, F : H, G : F> mixedBounds(f: F, g: G) {
    val a: Any = f
    val b: Any = g
    val c: String | E1 = g
    val d: String | RichError = g
    if (g is RichError) {
        val i: RichError = g
        val j: E1 = g
        val k: Any = g
    } else {
        val i: String = g
        val j: CharSequence = g
        val k: NonError = g
    }

    val l: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val m: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, equalityExpression, functionDeclaration, ifExpression,
intersectionType, isExpression, localProperty, nullableType, out, propertyDeclaration, smartcast, typeConstraint,
typeParameter */
