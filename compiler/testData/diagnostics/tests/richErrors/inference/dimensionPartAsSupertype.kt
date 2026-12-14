// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

fun <TA : NonError?, EA : RichError> nonErrorPart(x: TA | EA): TA = null!!
fun <TB : NonError?, EB : RichError> errorPart(x: TB | EB): EB = null!!

fun <FC> testNonErrorPart(f: FC, other: FC, e1: E1) {
    var a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>other<!>)
    if (other is String) {
        a = other
    }
    if (other is CharSequence?) {
        a = other
    }
    if (other is NonError?) {
        a = other
    }
    if (other != null) {
        a = other
    }
    a = other
    a = e1
    a = ""
    a = null
}

fun <FD> testErrorPart(f: FD, other: FD, e1: E1) {
    var a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>errorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>errorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>other<!>)
    if (other is E1) {
        a = other
    }
    if (other is E1?) {
        a = other
    }
    if (other is RichError) {
        a = other
    }
    if (other is String) {
        a = other
    }
    a = other
    a = e1
}

fun <FE, G : FE> testDependent(f: FE, g: G) {
    var a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
    a = g
    if (g is String) {
        a = g
    }
    var b = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>errorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    b = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>errorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
    b = g
    if (g is E1) {
        b = g
    }
}

fun <FF : Any> testNotNull(f: FF, n: FF?) {
    var a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    a = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    a = null
    if (n is String?) {
        a = n
    }
    var b = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    b = <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>nonErrorPart<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    b = null
    if (n is String?) {
        b = n
    }
}

/* GENERATED_FIR_TAGS: assignment, checkNotNullCall, classDeclaration, dnnType, equalityExpression, functionDeclaration,
ifExpression, intersectionType, isExpression, localProperty, nullableType, propertyDeclaration, smartcast, stringLiteral,
typeConstraint, typeParameter */
