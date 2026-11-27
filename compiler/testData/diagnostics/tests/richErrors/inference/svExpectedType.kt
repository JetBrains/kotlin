// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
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
    val a: String | E1 = materialize()
    val b: E1 | E2 = materialize()
    val c: E1 = materialize()
    val d: String? | E1 = materialize()
    val f: Inv<String | E1> = materializeInv()
    val g: Out<String | E1> = materializeOut()
    val h: String | E1 = id(materialize())
    takeUnion(materialize())
    takeErrors(materialize())
}

fun testMaterializeOrError() {
    val a: String | E1 = materializeOrError()
    val b: String | E1 | E2 = materializeOrError()
    val c: E1 = materializeOrError()
    val d: E1 | E2 = materializeOrError()
    val f: String = <!CANNOT_INFER_PARAMETER_TYPE, INITIALIZER_TYPE_MISMATCH!>materializeOrError<!>()
    val g = <!CANNOT_INFER_PARAMETER_TYPE!>materializeOrError<!>()
}

fun testBounded() {
    val a: String | E1 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>materializeNonError<!>()<!>
    val b: String | E1 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>materializeError<!>()<!>
    val c: E1 | E2 = materializeError()
    val d: E1 | E2 = <!TYPE_MISMATCH!><!INITIALIZER_TYPE_MISMATCH!>materializeNonError<!>()<!>
    val f: String = materializeNonError()
    val g: E1 = materializeError()
}

fun testNothingPrimary(e1: E1, e2: E2, es: E1 | E2) {
    val a = errorOnly(e1)
    val a1: Nothing = errorOnly(e1)
    val b = errorOnly(es)
    val b1: E2 = errorOnly(es)
    val c = split(e1)
    val d = split(es)
    val f = splitNonError(e1)
    val g = splitNonError(es)
    val h = select(e1, null!!)
    val i = select(es, e1)
    val i1: E1 | E2 = select(es, e1)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, intersectionType, localProperty,
nullableType, out, propertyDeclaration, typeConstraint, typeParameter */
