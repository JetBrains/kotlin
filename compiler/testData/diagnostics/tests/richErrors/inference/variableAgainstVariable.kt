// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2

fun <T> foo(x: T | E1): T = null!!
fun <E : RichError> bar(x: String | E | E1): E = null!!

fun <U> id(x: U): U = x
fun <S> select(a: S, b: S): S = a
fun <M> materialize(): M = null!!
fun <M : RichError> materializeError(): M = null!!

fun testIdInside(s: String, e1: E1, e2: E2, u1: String | E1, u12: String | E1 | E2) {
    val a = foo(id(s))
    val b = foo(id(u1))
    val b1: String = foo(id(u1))
    val c = foo(id(u12))
    val c1: String | E2 = foo(id(u12))
    val d = foo(id(e1))
    val f = foo(id(e2))
}

fun testSelectInside(s: String, e1: E1, e2: E2, u1: String | E1) {
    val a = foo(select(s, e1))
    val b = foo(select(s, e2))
    val c = foo(select(u1, e2))
    val d = foo(select(e1, e2))
}

fun testMaterialize() {
    val a: String = foo(materialize())
    val b: String | E2 = foo(materialize())
    val c = foo<String>(materialize())
    val d = foo(materialize<String | E1 | E2>())
}

fun testBar(u1: String | E1, u12: String | E1 | E2) {
    val a = bar(id(u1))
    val b = bar(id(u12))
    val b1: E2 = bar(id(u12))
    val c: E2 = <!TYPE_MISMATCH!>bar(materializeError())<!>
}

fun testChain(u12: String | E1 | E2) {
    val a = foo(foo(u12))
    val b = id(foo(id(u12)))
    val c = foo(id(id(u12)))
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, intersectionType, localProperty,
nullableType, propertyDeclaration, typeConstraint, typeParameter */
