// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2
error class E3

fun <EA : RichError> bar(x: String | EA | E1): EA = null!!
fun <EB : RichError> barAndValue(x: String | EB | E1, y: EB): EB = null!!
fun <EC : RichError> barAndConsumer(x: String | EC | E1, y: (EC) -> Unit): EC = null!!

fun <U> id(x: U): U = x
fun <M> materialize(): M = null!!

fun testSingleArgument(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2) {
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>bar<!>(id(s))
    val b = bar(id(e1))
    val c = bar(id(e2))
    val d = bar(id(u1))
    val f = bar(id(u12))
}

fun testWithValue(e3: E3, u1: String | E1, u12: String | E1 | E2, u123: String | E1 | E2 | E3) {
    val a = barAndValue(id(u1), e3)
    val a1: E3 = <!INITIALIZER_TYPE_MISMATCH!>barAndValue<!>(id(u1), e3)

    val b = barAndValue(id(u12), e3)
    val b1: E2 | E3 = <!INITIALIZER_TYPE_MISMATCH!>barAndValue<!>(id(u12), e3)

    val c = barAndValue(id(u123), e3)
    val c1: E2 | E3 = <!INITIALIZER_TYPE_MISMATCH!>barAndValue<!>(id(u123), e3)
}

fun testWithConsumer(u1: String | E1, u12: String | E1 | E2) {
    barAndConsumer(id(u1)) { }
    barAndConsumer(id(u12)) { val x: E2 = <!INITIALIZER_TYPE_MISMATCH!>it<!> }
}

fun testMaterialize(e3: E3) {
    val a: E2 = bar(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>)
    val b: E2 | E3 = barAndValue(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>, e3)
    val c = barAndValue(materialize<String | E1 | E2>(), e3)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionalType, lambdaLiteral,
localProperty, nullableType, propertyDeclaration, typeConstraint, typeParameter */
