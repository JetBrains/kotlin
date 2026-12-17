// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92918
interface Foo

fun <K> dnn(k: K): K & Any = k!!
fun needAny(x: Any) {}

fun <S> test(x: S) {
    if (x is Foo?) {
        needAny(<!ARGUMENT_TYPE_MISMATCH!>dnn(x)<!>)
        val y: S & Any = <!INITIALIZER_TYPE_MISMATCH!>dnn<!>(x)
    }
}

fun <S> flexible(l: java.util.ArrayList<S>) {
    val x = l.get(0)
    if (x is Foo?) needAny(<!ARGUMENT_TYPE_MISMATCH!>dnn(x)<!>)
}

class Inv<X>(var v: X)
fun <K> dnnInv(k: K): Inv<K & Any> = Inv(k!!)

fun <S> unsound(x: S) {
    if (x is Foo?) {
        val i = dnnInv(x)
        i.v = x
    }
}

/* GENERATED_FIR_TAGS: assignment, checkNotNullCall, classDeclaration, dnnType, functionDeclaration, ifExpression,
integerLiteral, interfaceDeclaration, intersectionType, isExpression, localProperty, nullableType, outProjection,
primaryConstructor, propertyDeclaration, smartcast, typeParameter */
