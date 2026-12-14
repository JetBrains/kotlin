// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2
error class E3
error class E4

class In<in C>

fun <K> twoIns(a: In<K>, b: In<K>): K = null!!
fun <K> threeIns(a: In<K>, b: In<K>, c: In<K>): K = null!!
fun <K> manyIns(vararg x: In<K>): K = null!!
fun <K> inOf(k: K): In<K> = In()
fun <S> select(a: S, b: S): S = a
fun <T> withoutE1(x: T | E1): T = null!!
fun <E : RichError> errorOf(x: String | E): E = null!!

fun <T : CharSequence | E1, A : Any, N, R : RichError> test(
    inT: In<T>, inA: In<A>, inN: In<N>, inR: In<R>, inS12: In<String | E1 | E2>,
) {
    val a = twoIns(inT, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val a1: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inT, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val a2: T = twoIns(inT, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)

    val b = twoIns(inA, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val b1: String | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inA, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val b2: A = twoIns(inA, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)

    val c = twoIns(inN, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val c1: String | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inN, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val c2: N = twoIns(inN, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)

    val d = twoIns(inR, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val d1: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inR, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val d2: R = twoIns(inR, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
}

// TODO: review (the comments below describe the types that should be inferred)
fun <T : CharSequence | E1> unionsWithTypeParameters(
    inT: In<T>, inT2: In<T | E2>, inS1: In<String | E1>, inS2: In<String | E2>, inAny: In<Any>,
) {
    // T & String | T & RichError
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS1<!>)
    val a1: T = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS1<!>)
    val a2: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS1<!>)

    // T & String | E2
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS2<!>)
    val b1: T | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS2<!>)
    val b2: String | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, <!ARGUMENT_TYPE_MISMATCH!>inS2<!>)

    // T
    val c = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, inT)

    // T | E2
    val d = twoIns(<!ARGUMENT_TYPE_MISMATCH!>inT2<!>, inAny)
}

fun <R : RichError, T : CharSequence | R> errorTypeParameterInBound(inT: In<T>, inS1: In<String | E1>) {
    // T & String | T & E1
    val a = twoIns(inT, <!ARGUMENT_TYPE_MISMATCH!>inS1<!>)
    val a1: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>twoIns<!>(inT, <!ARGUMENT_TYPE_MISMATCH!>inS1<!>)
}

fun <F : E1 | E2, G : E2 | E3, H : E1 | E3, D : E3 | E4> typeParametersWithErrorBounds(
    inF: In<String | F>, inG: In<String | G>, inH: In<String | H>, inD: In<String | D>,
) {
    // String | F & G
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inF<!>, <!ARGUMENT_TYPE_MISMATCH!>inG<!>)
    // String, as `F` and `D` have no common rich errors
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inF<!>, <!ARGUMENT_TYPE_MISMATCH!>inD<!>)
    // String, as `F & G` holds only `E2`, and `H` doesn't
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>threeIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inF<!>, <!ARGUMENT_TYPE_MISMATCH!>inG<!>, <!ARGUMENT_TYPE_MISMATCH!>inH<!>)
}

fun <A : RichError, B : RichError, C : RichError> sharedError(inA: In<A | E1>, inB: In<B | E1>, inC: In<C | E1>) {
    // A & B | E1
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>twoIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inA<!>, <!ARGUMENT_TYPE_MISMATCH!>inB<!>)
    // A & B & C | E1
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>threeIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inA<!>, <!ARGUMENT_TYPE_MISMATCH!>inB<!>, <!ARGUMENT_TYPE_MISMATCH!>inC<!>)
}

fun <A : RichError, B : RichError, C : RichError> severalSharedErrors(
    inA: In<A | E1 | E3>, inB: In<B | E1 | E3>, inC: In<C | E2 | E3>,
) {
    // (A | E1 | E3) & (B | E1 | E3) & (C | E2 | E3)
    // It's `A & B & C | C & E1 | E3 | A & B & E2`: `C & E1` is there, as `C` might be `E1`, and such a rich error fits every type,
    // the same for `A & B & E2`. But it would have several components that depend on type arguments, so the intersection is kept.
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>threeIns<!>(<!ARGUMENT_TYPE_MISMATCH!>inA<!>, <!ARGUMENT_TYPE_MISMATCH!>inB<!>, <!ARGUMENT_TYPE_MISMATCH!>inC<!>)
}

fun <R : RichError, T : Any> singleHead(
    inR: In<R>, inT: In<T>, inS12: In<String | E1 | E2>, inE1: In<E1>, inE4: In<E4>, e3: E3,
) {
    // R & (E1 | E2), and not R & E1 | R & E2
    val a = twoIns(inR, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val a1: R = a
    val a2: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>a<!>

    // T & String | T & (E1 | E2)
    val b = twoIns(inT, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)

    // R & (E1 | E2)
    val c = errorOf(a)

    // R & E2, but it's R & (E1 | E2) for now: the listed errors are subtracted only when they cover all the rich errors
    val d = withoutE1(a)

    // R & (E1 | E2) | E3
    val f = select(a, e3)

    // R & E1
    val g = twoIns(inOf(f), inE1)

    // Nothing: `R & (E1 | E2) | E3` and `E4` have no common rich errors
    val h = twoIns(inOf(f), inE4)
}

// The intersections that are covered by `E1` are not produced, otherwise there would be 2^20 of them
fun <
    R1 : RichError, R2 : RichError, R3 : RichError, R4 : RichError, R5 : RichError,
    R6 : RichError, R7 : RichError, R8 : RichError, R9 : RichError, R10 : RichError,
    R11 : RichError, R12 : RichError, R13 : RichError, R14 : RichError, R15 : RichError,
    R16 : RichError, R17 : RichError, R18 : RichError, R19 : RichError, R20 : RichError,
> manySharedErrors(
    in1: In<R1 | E1>, in2: In<R2 | E1>, in3: In<R3 | E1>, in4: In<R4 | E1>, in5: In<R5 | E1>,
    in6: In<R6 | E1>, in7: In<R7 | E1>, in8: In<R8 | E1>, in9: In<R9 | E1>, in10: In<R10 | E1>,
    in11: In<R11 | E1>, in12: In<R12 | E1>, in13: In<R13 | E1>, in14: In<R14 | E1>, in15: In<R15 | E1>,
    in16: In<R16 | E1>, in17: In<R17 | E1>, in18: In<R18 | E1>, in19: In<R19 | E1>, in20: In<R20 | E1>,
) {
    // R1 & .. & R20 | E1
    val a = <!CANNOT_INFER_PARAMETER_TYPE!>manyIns<!>(
        <!ARGUMENT_TYPE_MISMATCH!>in1<!>, <!ARGUMENT_TYPE_MISMATCH!>in2<!>, <!ARGUMENT_TYPE_MISMATCH!>in3<!>, <!ARGUMENT_TYPE_MISMATCH!>in4<!>, <!ARGUMENT_TYPE_MISMATCH!>in5<!>, <!ARGUMENT_TYPE_MISMATCH!>in6<!>, <!ARGUMENT_TYPE_MISMATCH!>in7<!>, <!ARGUMENT_TYPE_MISMATCH!>in8<!>, <!ARGUMENT_TYPE_MISMATCH!>in9<!>, <!ARGUMENT_TYPE_MISMATCH!>in10<!>,
        <!ARGUMENT_TYPE_MISMATCH!>in11<!>, <!ARGUMENT_TYPE_MISMATCH!>in12<!>, <!ARGUMENT_TYPE_MISMATCH!>in13<!>, <!ARGUMENT_TYPE_MISMATCH!>in14<!>, <!ARGUMENT_TYPE_MISMATCH!>in15<!>, <!ARGUMENT_TYPE_MISMATCH!>in16<!>, <!ARGUMENT_TYPE_MISMATCH!>in17<!>, <!ARGUMENT_TYPE_MISMATCH!>in18<!>, <!ARGUMENT_TYPE_MISMATCH!>in19<!>, <!ARGUMENT_TYPE_MISMATCH!>in20<!>,
    )
}

fun <R : RichError, Q : RichError> keptIntersections(
    inR: In<R>, inQ: In<Q>, inS12: In<String | E1 | E2>, inS23: In<String | E2 | E3>, s: String,
) {
    val r = twoIns(inR, <!ARGUMENT_TYPE_MISMATCH!>inS12<!>)
    val q = twoIns(inQ, <!ARGUMENT_TYPE_MISMATCH!>inS23<!>)
    // String | R & (E1 | E2)
    val a = select(s, r)
    // String | Q & (E2 | E3)
    val b = select(s, q)
    // String | R & Q & E2: the components of the kept intersections are intersected, and not the intersections as they are
    val c = twoIns(inOf(a), inOf(b))
}

fun <T : CharSequence | E1> smartCast(x: String | E1 | E2, t: T) {
    if (x === t) {
        val y: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>x<!>
    }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, functionDeclaration, ifExpression, in,
intersectionType, localProperty, nullableType, propertyDeclaration, smartcast, typeConstraint, typeParameter, vararg */
