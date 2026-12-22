// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1
error class E2
error class E3
error class E4

class In<in C>

fun <K> twoIns(a: In<K>, b: In<K>): K = null!!
fun <K> inOf(k: K): In<K> = In()
fun <T> withoutE1(x: T | E1): T = null!!

fun <F : E1 | E2, D : E3 | E4, T : CharSequence | E1, U> withoutUnions(
    inF: In<F>, inD: In<D>, inT: In<T>, inU: In<U>, inE1: In<E1>, inE2: In<E2>, t: T, c: Boolean,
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
        // Nothing: `E2` doesn't fit the bound of `T`
        val a = twoIns(inT, inE2)
    }
    if (c) {
        // Nothing: `T & NonError?` holds no rich errors
        val a = twoIns(inOf(withoutE1(t)), inE1)
    }
    // T & RichError
    val b = twoIns(inT, inE1)
    // U & E1
    val d = twoIns(inU, inE1)
    // T & U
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

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, ifExpression, in, intersectionType,
localProperty, nullableType, propertyDeclaration, typeConstraint, typeParameter */
