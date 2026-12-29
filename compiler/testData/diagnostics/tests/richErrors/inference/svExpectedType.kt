// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class Inv<I>
class Out<out O>

fun <MA> materialize(): MA = null!!
fun <MB> materializeOrError(): MB | E1 = null!!
fun <MC : NonError?> materializeNonError(): MC = null!!
fun <MD : RichError> materializeError(): MD = null!!
fun <ME> materializeInv(): Inv<ME> = null!!
fun <MF> materializeOut(): Out<MF> = null!!
fun <U> id(x: U): U = x
fun <S> select(a: S, b: S): S = a
fun <TG> errorOnly(x: TG | E1): TG = null!!
fun <TH, EH : RichError> split(x: <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>TH | EH<!>): Out<TH> = null!!
fun <TI : NonError?, EI : RichError> splitNonError(x: TI | EI): Out<TI> = null!!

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
    val a: String | E1 = materializeNonError()
    val b: String | E1 = materializeError()
    val c: E1 | E2 = materializeError()
    val d: E1 | E2 = materializeNonError()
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
