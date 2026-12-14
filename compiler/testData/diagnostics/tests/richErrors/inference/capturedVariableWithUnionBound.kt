// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

class Box<X : String | E1>

fun <U : String | E1> boxOut(): Box<<!UPPER_BOUND_VIOLATED!>out U<!>> = null!!
fun takeBox(b: Box<out String | E1>) {}
fun takeStringBox(b: Box<out String>) {}

// `Uv` is intersected with the bound of `X` when `Box<out Uv>` is captured
fun test() {
    <!INAPPLICABLE_CANDIDATE!>takeBox<!>(<!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boxOut<!>())
    <!INAPPLICABLE_CANDIDATE!>takeStringBox<!>(<!CANNOT_INFER_PARAMETER_TYPE, INAPPLICABLE_CANDIDATE!>boxOut<!>())
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, outProjection, typeConstraint,
typeParameter */
