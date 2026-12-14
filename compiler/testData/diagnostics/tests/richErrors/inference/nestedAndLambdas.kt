// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class Inv<I>(val x: I)
class Out<out O>(val x: O)
class In<in C> {
    fun consume(x: C) {}
}

fun <TA> takeList(x: List<TA>): TA = null!!
fun <TB> takeListOfUnion(x: List<TB | E1>): TB = null!!
fun <TC> takeInv(x: Inv<TC>): TC = null!!
fun <TD> takeInvOfUnion(x: Inv<TD | E1>): TD = null!!
fun <TE> takeIn(x: In<TE>): TE = null!!
fun <TF> takeInOfUnion(x: In<TF | E1>): TF = null!!

fun <RG> myRun(block: () -> RG): RG = block()
fun <P, RH> myLet(p: P, block: (P) -> RH): RH = block(p)

fun testNested(
    ls: List<String>, lu1: List<String | E1>, lu12: List<String | E1 | E2>, le: List<E1>,
    iu1: Inv<String | E1>, iu12: Inv<String | E1 | E2>, `is`: Inv<String>,
    inU1: In<String | E1>, inS: In<String>,
) {
    val a = takeList(lu1)
    val a1: String | E1 = takeList(lu1)

    val b = takeListOfUnion(ls)
    val c = takeListOfUnion(lu1)
    val c1: String = <!INITIALIZER_TYPE_MISMATCH!>takeListOfUnion<!>(lu1)
    val d = takeListOfUnion(lu12)
    val d1: String | E2 = <!INITIALIZER_TYPE_MISMATCH!>takeListOfUnion<!>(lu12)
    val f = takeListOfUnion(le)

    val g = <!CANNOT_INFER_PARAMETER_TYPE!>takeInv<!>(<!ARGUMENT_TYPE_MISMATCH!>iu1<!>)
    val h = <!CANNOT_INFER_PARAMETER_TYPE!>takeInvOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>iu1<!>)
    val h1: String = takeInvOfUnion(<!ARGUMENT_TYPE_MISMATCH!>iu1<!>)
    val i = <!CANNOT_INFER_PARAMETER_TYPE!>takeInvOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>iu12<!>)
    val j = <!CANNOT_INFER_PARAMETER_TYPE!>takeInvOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>`is`<!>)

    val k = <!CANNOT_INFER_PARAMETER_TYPE!>takeIn<!>(<!ARGUMENT_TYPE_MISMATCH!>inU1<!>)
    val l = <!CANNOT_INFER_PARAMETER_TYPE!>takeInOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>inU1<!>)
    val m = <!CANNOT_INFER_PARAMETER_TYPE!>takeInOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>inS<!>)

    val o = Out(if (ls.isEmpty()) E1() else "")
    val o1: Out<String | E1> = <!INITIALIZER_TYPE_MISMATCH!>Out<!>(if (ls.isEmpty()) E1() else "")
    val p = Inv(if (ls.isEmpty()) E1() else "")
}

fun testLambdas(c: Boolean, s: String, e1: E1, u1: String | E1, u12: String | E1 | E2) {
    val a = myRun { if (c) s else e1 }
    val a1: String | E1 = <!INITIALIZER_TYPE_MISMATCH!>myRun<!> { if (c) s else e1 }

    val b = myRun {
        if (c) return@myRun e1
        s
    }

    val d = myLet(u1) { it }
    val f = myLet(u12) { x -> if (x is E1) s else x }
    val g = myLet(u1) { x ->
        if (x is E1) return@myLet 1
        x.length
    }

    val h = <!TYPE_MISMATCH!>myRun { myRun { u1 } }<!>
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionalType, ifExpression, in,
integerLiteral, isExpression, lambdaLiteral, localProperty, nullableType, out, primaryConstructor, propertyDeclaration,
smartcast, stringLiteral, typeParameter */
