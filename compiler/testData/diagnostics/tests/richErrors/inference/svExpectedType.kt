// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class Inv<I>
class Out<out O>

fun <M> materialize(): M = null!!
fun <M> materializeOrError(): M | E1 = null!!
fun <M : NonError?> materializeNonError(): M = null!!
fun <M : RichError> materializeError(): M = null!!
fun <M> materializeInv(): Inv<M> = null!!
fun <M> materializeOut(): Out<M> = null!!
fun <U> id(x: U): U = x
fun <S> select(a: S, b: S): S = a
fun <T> errorOnly(x: T | E1): T = null!!
fun <T, E : RichError> split(x: <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>T | E<!>): Out<T> = null!!
fun <T : NonError?, E : RichError> splitNonError(x: T | E): Out<T> = null!!

fun takeUnion(x: String | E1) {}
fun takeErrors(x: E1 | E2) {}

fun testMaterialize() {
    val a: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()
    val b: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()
    val c: E1 = materialize()
    val d: String? | E1 = materialize()
    val f: Inv<String | E1> = <!CANNOT_INFER_PARAMETER_TYPE!>materializeInv<!>()
    val g: Out<String | E1> = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOut<!>()
    val h: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>id<!>(<!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>())
    takeUnion(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>)
    takeErrors(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>)
}

fun testMaterializeOrError() {
    val a: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOrError<!>()
    val b: String | E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOrError<!>()
    val c: E1 = materializeOrError()
    val d: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOrError<!>()
    val f: String = <!CANNOT_INFER_PARAMETER_TYPE, INITIALIZER_TYPE_MISMATCH!>materializeOrError<!>()
    val g = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOrError<!>()
}

fun testBounded() {
    val a: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeNonError<!>()
    val b: String | E1 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeError<!>()
    val c: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeError<!>()
    val d: E1 | E2 = <!CANNOT_INFER_PARAMETER_TYPE!>materializeNonError<!>()
    val f: String = materializeNonError()
    val g: E1 = materializeError()
}

fun testNothingPrimary(e1: E1, e2: E2, es: E1 | E2) {
    val a = errorOnly(e1)
    val a1: Nothing = <!INITIALIZER_TYPE_MISMATCH!>errorOnly<!>(e1)
    val b = errorOnly(es)
    val b1: E2 = <!INITIALIZER_TYPE_MISMATCH!>errorOnly<!>(es)
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>split<!>(e1)
    val d = <!CANNOT_INFER_PARAMETER_TYPE!>split<!>(es)
    val f = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>splitNonError<!>(<!ARGUMENT_TYPE_MISMATCH!>e1<!>)
    val g = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>splitNonError<!>(<!ARGUMENT_TYPE_MISMATCH!>es<!>)
    val h = select(e1, null!!)
    val i = select(es, e1)
    val i1: E1 | E2 = select(es, e1)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, localProperty, nullableType, out,
propertyDeclaration, typeConstraint, typeParameter */
