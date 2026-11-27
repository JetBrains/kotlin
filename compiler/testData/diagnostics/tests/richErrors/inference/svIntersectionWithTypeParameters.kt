// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class In<in C>

fun <K> twoIns(a: In<K>, b: In<K>): K = null!!

fun <T : CharSequence | E1, A : Any, N, R : RichError> test(
    inT: In<T>, inA: In<A>, inN: In<N>, inR: In<R>, inS12: In<String | E1 | E2>,
) {
    val a = <!TYPE_MISMATCH!>twoIns(inT, inS12)<!>
    val a1: String | E1 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inT, inS12)<!>
    val a2: T = <!TYPE_MISMATCH!>twoIns(inT, inS12)<!>

    val b = <!TYPE_MISMATCH!>twoIns(inA, inS12)<!>
    val b1: String | E1 | E2 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inA, inS12)<!>
    val b2: A = <!TYPE_MISMATCH!>twoIns(inA, inS12)<!>

    val c = <!TYPE_MISMATCH!>twoIns(inN, inS12)<!>
    val c1: String | E1 | E2 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inN, inS12)<!>
    val c2: N = <!TYPE_MISMATCH!>twoIns(inN, inS12)<!>

    val d = <!TYPE_MISMATCH!>twoIns(inR, inS12)<!>
    val d1: E1 | E2 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inR, inS12)<!>
    val d2: R = <!TYPE_MISMATCH!>twoIns(inR, inS12)<!>
}

fun <T : CharSequence | E1> smartCast(x: String | E1 | E2, t: T) {
    if (x === t) {
        val y: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>x<!>
    }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, functionDeclaration, ifExpression, in,
intersectionType, localProperty, nullableType, propertyDeclaration, smartcast, typeConstraint, typeParameter */
