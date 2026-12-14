// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

fun <TA : CharSequence> bounded(x: TA): TA = x
fun <TB : NonError?> nonError(x: TB): TB = x
fun <TC : NonError> nonErrorNotNull(x: TC): TC = x
fun <E : RichError> richError(x: E): E = x
fun <TD : CharSequence | E1> unionBound(x: TD): TD = x
fun <TE : Any> anyBound(x: TE): TE = x
fun <TF> unbounded(x: TF): TF = x

fun test(s: String, i: Int, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, es: E1 | E2) {
    bounded(s)
    <!CANNOT_INFER_PARAMETER_TYPE!>bounded<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>bounded<!>(<!ARGUMENT_TYPE_MISMATCH!>e1<!>)

    nonError(s)
    <!CANNOT_INFER_PARAMETER_TYPE!>nonError<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>nonError<!>(<!ARGUMENT_TYPE_MISMATCH!>e1<!>)
    nonError(null)

    nonErrorNotNull(s)
    <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorNotNull<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)

    richError(e1)
    richError(es)
    <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>s<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)

    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(s)
    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(e1)
    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(u1)
    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(u12)
    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(e2)
    <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(i)

    anyBound(s)
    anyBound(e1)
    anyBound(u1)
    <!CANNOT_INFER_PARAMETER_TYPE!>anyBound<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
}

fun testExplicitTypeArguments(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2) {
    unbounded<String | E1>(s)
    unbounded<String | E1>(e1)
    unbounded<String | E1>(u1)
    unbounded<String | E1>(<!ARGUMENT_TYPE_MISMATCH!>u12<!>)
    unbounded<String | E1>(<!ARGUMENT_TYPE_MISMATCH!>e2<!>)
    unbounded<String>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)
    unbounded<E1 | E2>(e1)
    unbounded<E1 | E2>(<!ARGUMENT_TYPE_MISMATCH!>s<!>)
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nullableType, typeConstraint, typeParameter */
