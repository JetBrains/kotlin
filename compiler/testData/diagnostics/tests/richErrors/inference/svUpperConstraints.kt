// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2
error class E3

class In<in C>

fun <TA> twoIns(a: In<TA>, b: In<TA>): TA = null!!
fun <TB> valueAndTwoIns(x: TB, a: In<TB>, b: In<TB>): TB = null!!
fun <TC> valueAndIn(x: TC, a: In<TC>): TC = null!!
fun <TD : CharSequence | E1> boundedMaterialize(): TD = null!!
fun <TE : CharSequence | E1> boundedIn(a: In<TE>): TE = null!!

fun testUpperOnly(
    inS12: In<String | E1 | E2>, inC1: In<CharSequence | E1>, inC: In<CharSequence>, inS: In<String>,
    inC23: In<CharSequence | E2 | E3>, inE1: In<E1>, inE12: In<E1 | E2>, inAny: In<Any>, inI1: In<Int | E1>,
) {
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val a1: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)

    val b = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inC)
    val b1: String = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inC)

    val c = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC23<!>)
    val c1: String | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC23<!>)

    val d = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inE1)
    val d1: E1 = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inE1)

    val f = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inE12<!>)
    val f1: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inE12<!>)

    val g = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inAny)
    val g1: String | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inS12<!>, inAny)

    val h = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inC1<!>, inS)

    val i = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inC1<!>, <!ARGUMENT_TYPE_MISMATCH!>inI1<!>)
}

fun testWithLower(
    s: String, e1: E1, e2: E2, u1: String | E1,
    inS12: In<String | E1 | E2>, inC1: In<CharSequence | E1>, inC: In<CharSequence>,
) {
    val a = valueAndTwoIns(s, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val b = valueAndTwoIns(e1, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val c = valueAndTwoIns(u1, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val d = valueAndTwoIns(e2, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val f = valueAndTwoIns(u1, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>, <!ARGUMENT_TYPE_MISMATCH!>inC<!>)

    val g = valueAndIn(s, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val h = valueAndIn(e1, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val i = valueAndIn(u1, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
}

fun testDeclaredBoundAndExpectedType(inS12: In<String | E1 | E2>, inS2: In<String | E2>) {
    val a: String | E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boundedMaterialize<!>()
    val b: String | E2 = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boundedMaterialize<!>()
    val c: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boundedMaterialize<!>()

    val d = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boundedIn<!>(inS12)
    val f = <!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boundedIn<!>(inS2)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, in, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
