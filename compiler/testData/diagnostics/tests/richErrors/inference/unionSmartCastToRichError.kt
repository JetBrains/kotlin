// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2

fun <T> id(x: T): T = x

fun test(x: String | E1 | E2, y: String | E1, z: String? | E1) {
    if (x is RichError) {
        val a = id(x)
        val b: String = <!INITIALIZER_TYPE_MISMATCH!>x<!>
        val c: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>x<!>
    }
    if (y is RichError) {
        val d = id(y)
        val e: String = <!INITIALIZER_TYPE_MISMATCH!>y<!>
        val f: E1 = <!INITIALIZER_TYPE_MISMATCH!>y<!>
    }
    if (z is RichError) {
        val g = id(z)
    }
    if (x is NonError) {
        val h = id(x)
        val i: E1 = <!INITIALIZER_TYPE_MISMATCH!>x<!>
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, ifExpression, isExpression, localProperty, nullableType,
propertyDeclaration, smartcast, typeParameter */
