// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

class Out<out T>

fun <E : RichError> onlyErrors(x: E): E = TODO()

fun <T : Any> notNull(x: T): T = TODO()

fun <H : E1 | E2, F : H, G : F> errorBounds(h: H, f: F, g: G, outF: Out<F>, outG: Out<G>) {
    val a: RichError = <!INITIALIZER_TYPE_MISMATCH!>h<!>
    val b: RichError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val c: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val d: Any = f
    val e: Any = g
    val i: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val j: E1 | E2 | E3 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val k: Out<RichError> = <!INITIALIZER_TYPE_MISMATCH!>outF<!>
    val l: Out<RichError> = <!INITIALIZER_TYPE_MISMATCH!>outG<!>
    val m: H = g

    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>h<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
    notNull(f)
    notNull(g)

    val n: NonError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val o: E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val p: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
}

fun <H : E1 | E2, F : H?, G : F> nullableErrorBounds(f: F, g: G, fn: F?) {
    val a: RichError? = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val b: RichError? = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val c: RichError? = <!INITIALIZER_TYPE_MISMATCH!>fn<!>
    val d: Any? = g

    val i: RichError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val j: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val k: Any = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    if (g != null) {
        val l: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
        val m: Any = g
    }
}

fun <H : String | E1, F : H, G : F> mixedBounds(f: F, g: G) {
    val a: Any = f
    val b: Any = g
    val c: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val d: String | RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    if (g is RichError) {
        val i: RichError = g
        val j: E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
        val k: Any = g
    } else {
        val i: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
        val j: CharSequence = <!INITIALIZER_TYPE_MISMATCH!>g<!>
        val k: NonError = g
    }

    val l: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val m: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, equalityExpression, functionDeclaration, ifExpression,
intersectionType, isExpression, localProperty, nullableType, out, propertyDeclaration, smartcast, typeConstraint,
typeParameter */
