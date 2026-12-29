// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1
error class E2
error class E3
error class E4

class In<in C>

fun <KA> twoIns(a: In<KA>, b: In<KA>): KA = null!!
fun <KB> inOf(k: KB): In<KB> = In()
fun <TC> withoutE1(x: TC | E1): TC = null!!
fun <S> select(a: S, b: S): S = a

fun <F : E1 | E2, D : E3 | E4, TD : CharSequence | E1, U> withoutUnions(
    inF: In<F>, inD: In<D>, inT: In<TD>, inU: In<U>, inE1: In<E1>, inE2: In<E2>, t: TD, c: Boolean,
) {
    if (c) {
        // Nothing: `F` and `D` have no common rich errors
        val a = twoIns(inF, inD)
    }
    if (c) {
        // E1 & E2: the intersection of classes is left as it is, so that it's reported
        val a = <!INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION_WARNING!>twoIns<!>(inE1, inE2)
    }
    if (c) {
        // Nothing: `E2` doesn't fit the bound of `TD`
        val a = twoIns(inT, inE2)
    }
    if (c) {
        // Nothing: `TD & NonError?` holds no rich errors
        val a = twoIns(inOf(withoutE1(t)), inE1)
    }
    // TD & RichError
    val b = twoIns(inT, inE1)
    // U & E1
    val d = twoIns(inU, inE1)
    // TD & U
    val f = twoIns(inT, inU)
}

fun withDimensionClasses(
    inString: In<String>, inRichError: In<RichError>, inNonError: In<NonError>, inE1: In<E1>, c: Boolean,
) {
    if (c) {
        // String & RichError: the intersection of classes is left as it is, so that it's reported
        val a = <!INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION_WARNING!>twoIns<!>(inString, inRichError)
    }
    if (c) {
        // E1 & NonError: the same
        val a = <!INFERRED_TYPE_VARIABLE_INTO_POSSIBLE_EMPTY_INTERSECTION!>twoIns<!>(inE1, inNonError)
    }
    if (c) {
        // NonError & RichError: left as it is too, but it's not reported
        val a = twoIns(inNonError, inRichError)
    }
    // String
    val b = twoIns(inString, inNonError)
    // E1
    val d = twoIns(inE1, inRichError)
}

fun <FE : E1 | E2, GE : E2 | E3, HE : E3 | E4> commonSupertypeWithIntersection(inF: In<FE>, inG: In<GE>, h: HE) {
    // FE & GE
    val a = twoIns(inF, inG)
    // E1 | E2 | E3 | E4, and not E2 | E3 | E4: `FE & GE` holds only `E2`, but only its first component is looked at
    val b = select(a, h)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, ifExpression, in, intersectionType,
localProperty, nullableType, propertyDeclaration, typeConstraint, typeParameter */
