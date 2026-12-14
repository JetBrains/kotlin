// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

class Out<out TA>

fun <E : RichError> onlyErrors(x: E): E = TODO()

fun <TB : Any> notNull(x: TB): TB = TODO()

fun <HC : E1 | E2, FC : HC, GC : FC> errorBounds(h: HC, f: FC, g: GC, outF: Out<FC>, outG: Out<GC>) {
    val a: RichError = <!INITIALIZER_TYPE_MISMATCH!>h<!>
    val b: RichError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val c: RichError = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val d: Any = f
    val e: Any = g
    val i: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val j: E1 | E2 | E3 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val k: Out<RichError> = <!INITIALIZER_TYPE_MISMATCH!>outF<!>
    val l: Out<RichError> = <!INITIALIZER_TYPE_MISMATCH!>outG<!>
    val m: HC = g

    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>h<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>onlyErrors<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
    notNull(f)
    notNull(g)

    val n: NonError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val o: E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
    val p: String = <!INITIALIZER_TYPE_MISMATCH!>g<!>
}

fun <HD : E1 | E2, FD : HD?, GD : FD> nullableErrorBounds(f: FD, g: GD, fn: FD?) {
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

fun <HE : String | E1, FE : HE, GE : FE> mixedBounds(f: FE, g: GE) {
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

// A rich error class is the union of the only component, so a type parameter with a union bound might be its subtype as well
fun <HF : <!FINAL_UPPER_BOUND!>E1<!>, FF : HF | E1, GF : FF> sameClassBound(f: FF, g: GF) {
    val a: RichError = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val b: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val c: E1 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
    val d: E1 = <!INITIALIZER_TYPE_MISMATCH!>g<!>

    val i: E2 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
}

fun <HG : E1?, FG : HG | E1> nullableSameClassBound(f: FG) {
    val a: E1? = <!INITIALIZER_TYPE_MISMATCH!>f<!>

    val i: E1 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
}

fun <HH : <!FINAL_UPPER_BOUND!>E1<!>, FH : HH | E2> differentClassBounds(f: FH) {
    val a: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>f<!>

    val i: E1 = <!INITIALIZER_TYPE_MISMATCH!>f<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, equalityExpression, functionDeclaration, ifExpression,
intersectionType, isExpression, localProperty, nullableType, out, propertyDeclaration, smartcast, typeConstraint,
typeParameter */
