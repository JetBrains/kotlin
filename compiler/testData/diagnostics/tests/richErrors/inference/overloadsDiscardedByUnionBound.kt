// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error object E1
error object E2
error object E3

class Inv2<A, B>

// The type variables of a `make` call are not fixed while the call is an argument, as they are in the invariant positions of its type.
// So it's the constraints of the outer candidate that are checked against the union bound, and a candidate is discarded
// when they contradict it: the other overload is chosen then, otherwise the call would be ambiguous.

// TAv <: FAv | E1, FAv <: CharSequence
fun <TA : FA | E1, FA : CharSequence> makeWithNonErrorVariable(): Inv2<TA, FA> = TODO()

// TBv <: String | EBv, EBv <: E1 | E3
fun <TB : String | EB, EB : E1 | E3> makeWithErrorVariable(): Inv2<TB, EB> = TODO()

fun takeNonError(x: Inv2<in Int, *>): Int = 1
fun takeNonError(x: Inv2<in String, *>): String = ""

fun takeRichError(x: Inv2<in E2, *>): Int = 1
fun takeRichError(x: Inv2<in E1, *>): String = ""

fun testNonErrorVariable() {
    // Int <: TAv => Int <: FAv | E1 => Int <: FAv, which contradicts FAv <: CharSequence
    val a: String = takeNonError(makeWithNonErrorVariable())
    // E2 <: TAv => E2 <: FAv | E1 => E2 <: FAv, as `E1` doesn't cover `E2`
    val b: String = takeRichError(<!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>makeWithNonErrorVariable<!>())
}

fun testErrorVariable() {
    // Int <: TBv => Int <: String | EBv => Nothing <: EBv && Int <: String
    val a: String = takeNonError(<!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>makeWithErrorVariable<!>())
    // E2 <: TBv => E2 <: String | EBv => E2 <: EBv, which contradicts EBv <: E1 | E3
    val b: String = takeRichError(<!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>makeWithErrorVariable<!>())
}

// The same when the overloads are the ones of the generic function itself: the contradiction is found
// while its candidate is checked, so the less specific one is chosen
fun <TC : FC | E1, FC : CharSequence> wrap(x: TC): Inv2<TC, FC> = TODO()
fun wrap(x: Any): Int = 1

fun testOverloadsOfGenericFunction() {
    val a: Int = wrap(1)
    val b: Int = wrap(E2)
    val c: Inv2<String, String> = wrap("")
    val d: Inv2<E1, *> = <!INITIALIZER_TYPE_MISMATCH!>wrap<!>(E1)
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, inProjection, integerLiteral, localProperty, nullableType,
objectDeclaration, propertyDeclaration, starProjection, stringLiteral, typeConstraint, typeParameter */
