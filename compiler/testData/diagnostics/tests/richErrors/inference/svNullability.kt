// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

fun <TA> nullableParameter(x: TA?): TA = null!!
fun <TB> dnnParameter(x: TB & Any): TB = null!!
fun <TC : Any> anyBound(x: TC): TC = null!!
fun <TD : Any> anyBoundNullable(x: TD?): TD = null!!
fun <TE> nullableUnion(x: TE? | E1): TE = null!!
fun <TF> dnnUnion(x: (TF & Any) | E1): TF = null!!
fun <TG> nullableReturn(x: TG): TG? = null
fun <TH> dnnReturn(x: TH): TH & Any = null!!
fun <S> select(a: S, b: S): S = a
fun <U> id(x: U): U = x

fun testNullableParameter(s: String, e1: E1, u1: String | E1, n: String? | E1, ne: E1?, n12: String? | E1 | E2) {
    val a = nullableParameter(u1)
    val b = nullableParameter(n)
    val b1: String | E1 = nullableParameter(n)
    val c = nullableParameter(e1)
    val d = nullableParameter(ne)
    val f = nullableParameter(n12)
}

fun testDnnParameter(s: String, e1: E1, u1: String | E1, n: String? | E1) {
    val a = dnnParameter(u1)
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>dnnParameter<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val c = dnnParameter(e1)
}

fun testAnyBound(s: String, e1: E1, u1: String | E1, n: String? | E1, ne: E1?) {
    val a = anyBound(u1)
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>anyBound<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val c = anyBoundNullable(u1)
    val d = anyBoundNullable(n)
    val d1: String | E1 = anyBoundNullable(n)
    val f = anyBoundNullable(ne)
}

fun testUnionWithNullablePrimary(s: String, ns: String?, e1: E1, e2: E2, u1: String | E1, n: String? | E1, n12: String? | E1 | E2) {
    val a = nullableUnion(s)
    val b = nullableUnion(ns)
    val c = nullableUnion(u1)
    val d = nullableUnion(n)
    val d1: String = <!INITIALIZER_TYPE_MISMATCH!>nullableUnion<!>(n)
    val f = nullableUnion(n12)
    val f1: String | E2 = <!INITIALIZER_TYPE_MISMATCH!>nullableUnion<!>(n12)
    val g = nullableUnion(e1)
    val h = nullableUnion(e2)
    val i = nullableUnion(null)
}

fun testUnionWithDnnPrimary(s: String, ns: String?, e1: E1, e2: E2, u1: String | E1, n: String? | E1, u12: String | E1 | E2) {
    val a = dnnUnion(s)
    val b = <!CANNOT_INFER_PARAMETER_TYPE!>dnnUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>ns<!>)
    val c = dnnUnion(u1)
    val d = <!CANNOT_INFER_PARAMETER_TYPE!>dnnUnion<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    val f = dnnUnion(u12)
    val g = dnnUnion(e1)
    val h = dnnUnion(e2)
}

fun testReturnTypes(u1: String | E1, n: String? | E1, e1: E1) {
    val a = nullableReturn(u1)
    val a1: String? | E1 = nullableReturn(u1)
    val b = nullableReturn(e1)
    val c = dnnReturn(n)
    val c1: String | E1 = dnnReturn(n)
    val d = dnnReturn(u1)
}

fun testSelectWithNull(s: String, e1: E1, u1: String | E1, n: String? | E1) {
    val a = select(u1, null)
    val a1: String? | E1 = select(u1, null)
    val b = select(e1, null)
    val c = select(null, e1)
    val d = select(n, s)
    val f = id(select(u1, null))
    val g = select(id(u1), id(null))
    val h = nullableParameter(select(u1, null))
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, dnnType, functionDeclaration, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
