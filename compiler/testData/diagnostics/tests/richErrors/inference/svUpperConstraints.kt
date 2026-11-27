// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2
error class E3

class In<in C>

fun <T> twoIns(a: In<T>, b: In<T>): T = null!!
fun <T> valueAndTwoIns(x: T, a: In<T>, b: In<T>): T = null!!
fun <T> valueAndIn(x: T, a: In<T>): T = null!!
fun <T : CharSequence | E1> boundedMaterialize(): T = null!!
fun <T : CharSequence | E1> boundedIn(a: In<T>): T = null!!

fun testUpperOnly(
    inS12: In<String | E1 | E2>, inC1: In<CharSequence | E1>, inC: In<CharSequence>, inS: In<String>,
    inC23: In<CharSequence | E2 | E3>, inE1: In<E1>, inE12: In<E1 | E2>, inAny: In<Any>, inI1: In<Int | E1>,
) {
    val a = <!TYPE_MISMATCH!>twoIns(inS12, inC1)<!>
    val a1: String | E1 = twoIns(inS12, inC1)

    val b = <!TYPE_MISMATCH!>twoIns(inS12, inC)<!>
    val b1: String = twoIns(inS12, inC)

    val c = <!TYPE_MISMATCH!>twoIns(inS12, inC23)<!>
    val c1: String | E2 = twoIns(inS12, inC23)

    val d = twoIns(inS12, inE1)
    val d1: E1 = twoIns(inS12, inE1)

    val f = twoIns(inS12, inE12)
    val f1: E1 | E2 = twoIns(inS12, inE12)

    val g = twoIns(inS12, inAny)
    val g1: String | E1 | E2 = twoIns(inS12, inAny)

    val h = twoIns(inC1, inS)

    val i = <!TYPE_MISMATCH!>twoIns(inC1, inI1)<!>
}

fun testWithLower(
    s: String, e1: E1, e2: E2, u1: String | E1,
    inS12: In<String | E1 | E2>, inC1: In<CharSequence | E1>, inC: In<CharSequence>,
) {
    val a = valueAndTwoIns(s, inS12, inC1)
    val b = valueAndTwoIns(e1, inS12, inC1)
    val c = valueAndTwoIns(u1, inS12, inC1)
    val d = valueAndTwoIns(e2, inS12, <!ARGUMENT_TYPE_MISMATCH!>inC1<!>)
    val f = valueAndTwoIns(u1, inS12, <!ARGUMENT_TYPE_MISMATCH!>inC<!>)

    val g = valueAndIn(s, inS12)
    val h = valueAndIn(e1, inS12)
    val i = valueAndIn(u1, inS12)
}

fun testDeclaredBoundAndExpectedType(inS12: In<String | E1 | E2>, inS2: In<String | E2>) {
    val a: String | E1 | E2 = <!TYPE_MISMATCH, UPPER_BOUND_VIOLATED!><!INITIALIZER_TYPE_MISMATCH!>boundedMaterialize<!>()<!>
    val b: String | E2 = <!TYPE_MISMATCH, UPPER_BOUND_VIOLATED!><!INITIALIZER_TYPE_MISMATCH!>boundedMaterialize<!>()<!>
    val c: E1 | E2 = <!TYPE_MISMATCH, UPPER_BOUND_VIOLATED!><!INITIALIZER_TYPE_MISMATCH!>boundedMaterialize<!>()<!>

    val d = <!TYPE_MISMATCH, UPPER_BOUND_VIOLATED!>boundedIn(inS12)<!>
    val f = <!TYPE_MISMATCH, UPPER_BOUND_VIOLATED!>boundedIn(inS2)<!>
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, in, intersectionType, localProperty,
nullableType, propertyDeclaration, typeConstraint, typeParameter */
