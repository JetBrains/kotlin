// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2
error class E3

fun <T : NonError?, E : RichError> split(x: T | E, t: (T) -> Unit, e: (E) -> Unit) {}
fun <T : NonError?, E : RichError> splitWithListed(x: T | E1 | E2 | E, t: (T) -> Unit, e: (E) -> Unit) {}
fun <M> materialize(): M = null!!

// `T` is fixed before `E`, so the upper constraint of `M` is a union that still holds the type variable of `E`
fun test() {
    split(materialize(), { x: String -> }, { y: E1 -> })
    splitWithListed(materialize(), { x: String -> }, { y: E3 -> })
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionalType, lambdaLiteral,
nullableType, typeConstraint, typeParameter */
