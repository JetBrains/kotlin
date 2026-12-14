// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DIAGNOSTICS: -ERROR_SUPPRESSION
error class E1
error class E2

@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
fun <TA> noInferResult(): @kotlin.internal.NoInfer TA = null!!

@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
fun <TB> noInferInUnion(x: TB, y: @kotlin.internal.NoInfer TB | E1): TB = x

@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
fun <E : RichError> noInferError(x: String | @kotlin.internal.NoInfer E | E1, y: E): E = y

fun <X> id(x: X): X = x

fun testVariableAgainstNoInfer(s: String, i: Int, e1: E1, e2: E2) {
    val a = noInferInUnion(s, id(s))
    val b = <!TYPE_MISMATCH!>noInferInUnion(s, id(e1))<!>
    val c = <!TYPE_MISMATCH!>noInferInUnion(s, id(i))<!>
    val d = <!TYPE_MISMATCH!>noInferInUnion(s, id(e2))<!>
}

fun testResult() {
    val a: String = <!CANNOT_INFER_PARAMETER_TYPE!>noInferResult<!>()
    val b: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>noInferResult<!>()
    val c: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>noInferResult<!>()
}

fun testPrimary(s: String, i: Int, e1: E1, e2: E2) {
    val a = noInferInUnion(s, s)
    val b = <!TYPE_MISMATCH!>noInferInUnion(s, e1)<!>
    val c = <!TYPE_MISMATCH!>noInferInUnion(s, i)<!>
    val d = <!TYPE_MISMATCH!>noInferInUnion(s, e2)<!>
}

fun testError(s: String, e1: E1, e2: E2, u12: String | E1 | E2) {
    val a = noInferError(s, e2)
    val b = noInferError(e2, e2)
    val c = <!TYPE_MISMATCH!>noInferError(u12, e2)<!>
    val d = <!TYPE_MISMATCH!>noInferError(e1, e2)<!>
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, localProperty, nullableType,
propertyDeclaration, stringLiteral, typeConstraint, typeParameter */
