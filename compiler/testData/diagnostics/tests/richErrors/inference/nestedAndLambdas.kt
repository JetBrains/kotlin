// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class Inv<I>(val x: I)
class Out<out O>(val x: O)
class In<in C> {
    fun consume(x: C) {}
}

fun <T> takeList(x: List<T>): T = null!!
fun <T> takeListOfUnion(x: List<T | E1>): T = null!!
fun <T> takeInv(x: Inv<T>): T = null!!
fun <T> takeInvOfUnion(x: Inv<T | E1>): T = null!!
fun <T> takeIn(x: In<T>): T = null!!
fun <T> takeInOfUnion(x: In<T | E1>): T = null!!

fun <R> myRun(block: () -> R): R = block()
fun <P, R> myLet(p: P, block: (P) -> R): R = block(p)

fun testNested(
    ls: List<String>, lu1: List<String | E1>, lu12: List<String | E1 | E2>, le: List<E1>,
    iu1: Inv<String | E1>, iu12: Inv<String | E1 | E2>, `is`: Inv<String>,
    inU1: In<String | E1>, inS: In<String>,
) {
    val a = takeList(lu1)
    val a1: String | E1 = takeList(lu1)

    val b = takeListOfUnion(ls)
    val c = takeListOfUnion(lu1)
    val c1: String = takeListOfUnion(lu1)
    val d = takeListOfUnion(lu12)
    val d1: String | E2 = takeListOfUnion(lu12)
    val f = takeListOfUnion(le)

    val g = takeInv(iu1)
    val h = takeInvOfUnion(iu1)
    val h1: String = takeInvOfUnion(iu1)
    val i = takeInvOfUnion(iu12)
    val j = <!CANNOT_INFER_PARAMETER_TYPE!>takeInvOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>`is`<!>)

    val k = takeIn(inU1)
    val l = takeInOfUnion(inU1)
    val m = <!CANNOT_INFER_PARAMETER_TYPE!>takeInOfUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>inS<!>)

    val o = Out(if (ls.isEmpty()) E1() else "")
    val o1: Out<String | E1> = Out(if (ls.isEmpty()) E1() else "")
    val p = Inv(if (ls.isEmpty()) E1() else "")
}

fun testLambdas(c: Boolean, s: String, e1: E1, u1: String | E1, u12: String | E1 | E2) {
    val a = myRun { if (c) s else e1 }
    val a1: String | E1 = myRun { if (c) s else e1 }

    val b = myRun {
        if (c) return@myRun e1
        s
    }

    val d = myLet(u1) { it }
    val f = myLet(u12) { x -> if (x is E1) s else x }
    val g = myLet(u1) { x ->
        if (x is E1) return@myLet 1
        x<!UNSAFE_CALL!>.<!>length
    }

    val h = myRun { myRun { u1 } }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionalType, ifExpression, in,
integerLiteral, isExpression, lambdaLiteral, localProperty, nullableType, out, primaryConstructor, propertyDeclaration,
smartcast, stringLiteral, typeParameter */
