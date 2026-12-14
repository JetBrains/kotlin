// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

fun <T : NonError?, E : RichError> nonErrorPart(x: T | E): T = null!!
fun <T : NonError?, E : RichError> errorPart(x: T | E): E = null!!

fun <F> testNonErrorPart(f: F, other: F, e1: E1) {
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

fun <F> testErrorPart(f: F, other: F, e1: E1) {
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

fun <F, G : F> testDependent(f: F, g: G) {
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

fun <F : Any> testNotNull(f: F, n: F?) {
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
