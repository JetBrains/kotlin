// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

class Box<X : String | E1>

fun <U : String | E1> boxOut(): Box<out U> = null!!
fun takeBox(b: Box<out String | E1>) {}
fun takeStringBox(b: Box<out String>) {}

// `Uv` is intersected with the bound of `X` when `Box<out Uv>` is captured
fun test() {
    takeBox(boxOut())
    takeStringBox(boxOut())
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, outProjection, typeConstraint,
typeParameter */
