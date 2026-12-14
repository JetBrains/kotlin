// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error object E1
error object E2
error object E3

fun <EA : RichError> listedFirst(x: E1 | EA): EA = null!!
fun <EB : RichError> listedFirstTwo(x: E1 | E2 | EB): EB = null!!
fun <EC : RichError> variableFirst(x: EC | E1): EC = null!!
fun <ED : RichError> nullableListedFirst(x: E1? | ED): ED = null!!

fun test(e12: E1 | E2, e23: E2 | E3, nullableE1: E1?) {
    <!CANNOT_INFER_PARAMETER_TYPE!>listedFirst<!>(E1)
    listedFirst(E2)
    listedFirst(e12)
    <!CANNOT_INFER_PARAMETER_TYPE!>listedFirst<!>(<!ARGUMENT_TYPE_MISMATCH!>""<!>)

    <!CANNOT_INFER_PARAMETER_TYPE!>listedFirstTwo<!>(E1)
    <!CANNOT_INFER_PARAMETER_TYPE!>listedFirstTwo<!>(E2)
    listedFirstTwo(E3)
    listedFirstTwo(e23)

    variableFirst(E1)
    variableFirst(E2)
    variableFirst(e12)
    <!CANNOT_INFER_PARAMETER_TYPE!>variableFirst<!>(<!ARGUMENT_TYPE_MISMATCH!>""<!>)

    <!CANNOT_INFER_PARAMETER_TYPE!>nullableListedFirst<!>(nullableE1)
    <!CANNOT_INFER_PARAMETER_TYPE!>nullableListedFirst<!>(null)
    nullableListedFirst(E2)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, functionDeclaration, nullableType, objectDeclaration, stringLiteral,
typeConstraint, typeParameter */
