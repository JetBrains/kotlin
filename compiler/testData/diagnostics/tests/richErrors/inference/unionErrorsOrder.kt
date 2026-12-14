// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1
error class E2

class Inv<I>(val x: I)

fun <TA> two(a: Inv<TA>, b: Inv<TA>): TA = null!!
fun <TB> invOf(x: TB): Inv<TB> = Inv(x)

fun testAssignment(a: Inv<String | E1 | E2>, b: Inv<String | E2 | E1>) {
    val x: Inv<String | E2 | E1> = <!INITIALIZER_TYPE_MISMATCH!>a<!>
    val y: Inv<String | E1 | E2> = <!INITIALIZER_TYPE_MISMATCH!>b<!>
}

fun testInference(a: Inv<String | E1 | E2>, b: Inv<String | E2 | E1>, u12: String | E1 | E2, u21: String | E2 | E1) {
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>two<!>(<!ARGUMENT_TYPE_MISMATCH!>a<!>, <!ARGUMENT_TYPE_MISMATCH!>b<!>)
    val d = two(<!ARGUMENT_TYPE_MISMATCH!>a<!>, invOf(u21))
    val f: Inv<String | E2 | E1> = <!INITIALIZER_TYPE_MISMATCH!>invOf<!>(u12)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, localProperty, nullableType,
primaryConstructor, propertyDeclaration, typeParameter */
