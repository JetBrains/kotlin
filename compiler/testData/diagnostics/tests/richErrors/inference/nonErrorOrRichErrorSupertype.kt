// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1

fun <TA> materialize(): TA = TODO()
fun <TB> id(x: TB): TB = x

fun takeAny(x: NonError | RichError) {}
fun takeNullableAny(x: NonError? | RichError) {}

fun test(s: String, e: E1, n: String?, se: String | E1) {
    takeAny(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>)
    takeAny(id(s))
    takeAny(id(e))
    takeAny(id(se))
    takeAny(<!ARGUMENT_TYPE_MISMATCH!>id(n)<!>)
    takeNullableAny(materialize())
    takeNullableAny(id(n))
    takeNullableAny(id(se))
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nullableType, typeParameter */
