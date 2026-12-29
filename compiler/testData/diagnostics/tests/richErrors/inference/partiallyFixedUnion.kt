// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2
error class E3

fun <TA : NonError?, EA : RichError> split(x: TA | EA, t: (TA) -> Unit, e: (EA) -> Unit) {}
fun <TB : NonError?, EB : RichError> splitWithListed(x: TB | E1 | E2 | EB, t: (TB) -> Unit, e: (EB) -> Unit) {}
fun <TC : NonError?, EC : RichError> splitErrorFirst(x: TC | EC, e: EC, t: (EC) -> TC) {}
fun <TD : NonError?, ED : RichError> splitErrorFirstWithListed(x: TD | E2 | ED, e: ED, t: (ED) -> TD) {}
fun <M> materialize(): M = null!!

// `TA` / `TB` is fixed before `EA` / `EB`, so the upper constraint of `M` is a union that still holds the type variable of
// `EA` / `EB`
fun test() {
    split(materialize(), { x: String -> }, { y: E1 -> })
    splitWithListed(materialize(), { x: String -> }, { y: E3 -> })
}

// `EC` / `ED` is fixed before `TC` / `TD`, so the first component of the union is still the type variable of `TC` / `TD`
fun testErrorFirst() {
    splitErrorFirst(materialize(), E1()) { "" }
    splitErrorFirstWithListed(materialize(), E1()) { "" }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionalType, lambdaLiteral,
nullableType, typeConstraint, typeParameter */
