// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

fun <TA : NonError?> nonError(x: TA): TA = x
fun <TB : NonError?> nonErrorOrE1(x: TB | E1): TB = null!!
fun <EC : RichError> richError(x: EC): EC = x
fun <ED : RichError> stringOrError(x: String | ED): ED = null!!
fun <TE : CharSequence | E1> unionBound(x: TE): TE = x
fun <TF : CharSequence | E1> unionBoundOrE2(x: TF | E2): TF = null!!
fun <TG : CharSequence? | E1> nullableUnionBound(x: TG): TG = x
fun <TH : NonError?, EH : RichError> pair(x: TH | EH): TH = null!!
fun <TI : NonError?, EI : RichError> pairError(x: TI | EI): EI = null!!
fun <TJ : NonError, EJ : RichError> pairNotNull(x: TJ | EJ): TJ = null!!
fun <TK, UK : TK> dependent(x: UK, y: TK): TK = y
fun <TL : CharSequence | E1, UL : TL> dependentUnion(x: UL): TL = null!!
fun <S> select(a: S, b: S): S = a
fun <UM> id(x: UM): UM = x

fun testNonError(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1) {
    val a = nonErrorOrE1(s)
    val b = nonErrorOrE1(u1)
    val c = nonErrorOrE1(e1)
    val d = nonErrorOrE1(n)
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
    val d = stringOrError(s)
    val f = stringOrError(e1)
    val g = stringOrError(u12)
    val h = stringOrError(select(s, e1))
    val j = stringOrError(id(u12))
    val k = <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e1)<!>)
}

fun testUnionBound(s: String, i: Int, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, u2: String | E2) {
    val a = unionBound(select(s, e1))
    val b = unionBound(id(u1))
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>unionBound<!>(<!ARGUMENT_TYPE_MISMATCH!>select(s, e2)<!>)
    val d = unionBoundOrE2(u12)
    val f = unionBoundOrE2(e2)
    val g = unionBoundOrE2(u2)
    val h = unionBoundOrE2(s)
    val j = <!CANNOT_INFER_PARAMETER_TYPE!>unionBound<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val k = nullableUnionBound(n)
    val l = nullableUnionBound(null)
    val m = nullableUnionBound(select(u1, null))
}

fun testPair(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2, n: String? | E1, es: E1 | E2, any: Any, na: Any?) {
    val a = pair(u12)
    val a1 = pairError(u12)
    val b = pair(n)
    val b1 = pairError(n)
    val c = pair(es)
    val c1 = pairError(es)
    val d = pair(s)
    val d1 = pairError(s)
    val f = pairNotNull(u1)
    val g = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>pairNotNull<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val h = pair(any)
    val h1 = pairError(any)
    val j = pair(na)
    val k = pair(null)
    val l = pair(select(s, e1))
    val l1 = pairError(select(s, e1))
}

fun testDependent(s: String, e1: E1, u1: String | E1, cs: CharSequence) {
    val a = dependent(e1, s)
    val b = dependent(u1, cs)
    val c = dependentUnion(s)
    val d = dependentUnion(e1)
    val f = dependentUnion(u1)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
