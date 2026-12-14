// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2

fun <TA> foo(x: TA | E1): TA = null!!

fun <EB : RichError> bar(x: String | EB): EB = null!!

fun <TC : NonError?, EC : RichError> baz(x: TC | EC, t: (TC) -> Unit, e: (EC) -> Unit) {}

fun testFoo(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, any: Any) {
    val a = foo(s)
    val a1: String = foo(s)

    val b = foo(e1)

    val c = foo(u1)
    val c1: String = <!INITIALIZER_TYPE_MISMATCH!>foo<!>(u1)

    val d = foo(u12)
    val d1: String | E2 = <!INITIALIZER_TYPE_MISMATCH!>foo<!>(u12)
    val d2: String = <!INITIALIZER_TYPE_MISMATCH!>foo<!>(u12)

    val f = foo(e2)
    val f1: E2 = foo(e2)

    val g = foo(n)
    val g1: String? = <!INITIALIZER_TYPE_MISMATCH!>foo<!>(n)

    val h = foo(any)
}

fun <G> testFooWithTypeParameter(g: G, ge: G | E1, ge2: G | E2) {
    val a = foo(g)
    val b = foo(ge)
    val b1: G = <!INITIALIZER_TYPE_MISMATCH!>foo<!>(ge)
    val c = foo(ge2)
}

fun testBar(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, i: Int | E1) {
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>bar<!>(s)
    val b = bar(u1)
    val b1: E1 = bar(u1)
    val c = bar(u12)
    val c1: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>bar<!>(u12)
    val d = bar(e2)
    val f = <!CANNOT_INFER_PARAMETER_TYPE!>bar<!>(<!ARGUMENT_TYPE_MISMATCH!>i<!>)
}

fun testBaz(s: String, u1: String | E1, u12: String | E1 | E2, e1: E1) {
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>baz<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ it.<!UNRESOLVED_REFERENCE!>length<!> }<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ val x: E1 = it }<!>)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>baz<!>(<!ARGUMENT_TYPE_MISMATCH!>u12<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ it.<!UNRESOLVED_REFERENCE!>length<!> }<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ val x: E1 | E2 = it }<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>baz<!>(s, { it.length }, <!CANNOT_INFER_PARAMETER_TYPE!>{ }<!>)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>baz<!>(<!ARGUMENT_TYPE_MISMATCH!>e1<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ }<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{ val x: E1 = it }<!>)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, dnnType, functionDeclaration, functionalType, lambdaLiteral,
localProperty, nullableType, propertyDeclaration, typeConstraint, typeParameter */
