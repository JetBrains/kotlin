// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

fun <T : NonError?> nonError(x: T): T = x
fun <T : NonError?> nonErrorOrE1(x: T | E1): T = null!!
fun <E : RichError> richError(x: E): E = x
fun <E : RichError> stringOrError(x: String | E): E = null!!
fun <T : CharSequence | E1> unionBound(x: T): T = x
fun <T : CharSequence | E1> unionBoundOrE2(x: T | E2): T = null!!
fun <T : CharSequence? | E1> nullableUnionBound(x: T): T = x
fun <T : NonError?, E : RichError> pair(x: T | E): T = null!!
fun <T : NonError?, E : RichError> pairError(x: T | E): E = null!!
fun <T : NonError, E : RichError> pairNotNull(x: T | E): T = null!!
fun <T, U : T> dependent(x: U, y: T): T = y
fun <T : CharSequence | E1, U : T> dependentUnion(x: U): T = null!!
fun <S> select(a: S, b: S): S = a
fun <U> id(x: U): U = x

fun testNonError(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1) {
    val a = nonErrorOrE1(s)
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorOrE1<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorOrE1<!>(<!ARGUMENT_TYPE_MISMATCH!>e1<!>)
    val d = <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorOrE1<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val f = <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorOrE1<!>(<!ARGUMENT_TYPE_MISMATCH!>u12<!>)
    val g = <!CANNOT_INFER_PARAMETER_TYPE!>nonErrorOrE1<!>(<!ARGUMENT_TYPE_MISMATCH!>e2<!>)
    val h = nonError(id(s))
    val i = <!CANNOT_INFER_PARAMETER_TYPE!>nonError<!>(<!ARGUMENT_TYPE_MISMATCH!>id(u1)<!>)
    val j = <!CANNOT_INFER_PARAMETER_TYPE!>nonError<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
}

fun testRichError(s: String, i: Int, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, es: E1 | E2, ne: E1?) {
    val a = richError(select(e1, e2))
    val b = richError(id(es))
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>ne<!>)
    val d = <!CANNOT_INFER_PARAMETER_TYPE!>stringOrError<!>(s)
    val f = stringOrError(e1)
    val g = stringOrError(u12)
    val h = <!CANNOT_INFER_PARAMETER_TYPE!>stringOrError<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
    val j = stringOrError(id(u12))
    val k = <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
}

fun testUnionBound(s: String, i: Int, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, u2: String | E2) {
    val a = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(select(s, e1))
    val b = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(id(u1))
    val c = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(select(s, e2))
    val d = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBoundOrE2<!>(u12)
    val f = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBoundOrE2<!>(e2)
    val g = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBoundOrE2<!>(u2)
    val h = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBoundOrE2<!>(s)
    val j = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>unionBound<!>(n)
    val k = <!CANNOT_INFER_PARAMETER_TYPE!>nullableUnionBound<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val l = nullableUnionBound(null)
    val m = <!CANNOT_INFER_PARAMETER_TYPE!>nullableUnionBound<!>(<!ARGUMENT_TYPE_MISMATCH!>select(u1, null)<!>)
}

fun testPair(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, es: E1 | E2, any: Any, na: Any?) {
    val a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>u12<!>)
    val a1 = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(<!ARGUMENT_TYPE_MISMATCH!>u12<!>)
    val b = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val b1 = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val c = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>es<!>)
    val c1 = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(<!ARGUMENT_TYPE_MISMATCH!>es<!>)
    val d = <!CANNOT_INFER_PARAMETER_TYPE!>pair<!>(s)
    val d1 = <!CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(s)
    val f = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairNotNull<!>(<!ARGUMENT_TYPE_MISMATCH!>u1<!>)
    val g = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairNotNull<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val h = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>any<!>)
    val h1 = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(<!ARGUMENT_TYPE_MISMATCH!>any<!>)
    val j = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>na<!>)
    val k = <!CANNOT_INFER_PARAMETER_TYPE!>pair<!>(null)
    val l = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pair<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
    val l1 = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairError<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
}

fun testDependent(s: String, e1: E1, u1: String | E1, cs: CharSequence) {
    val a = dependent(e1, s)
    val b = dependent(u1, cs)
    val c = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>dependentUnion<!>(s)
    val d = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>dependentUnion<!>(e1)
    val f = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>dependentUnion<!>(u1)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
