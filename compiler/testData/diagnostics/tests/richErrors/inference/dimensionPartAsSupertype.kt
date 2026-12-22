// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

fun <T : NonError?, E : RichError> nonErrorPart(x: T | E): T = null!!
fun <T : NonError?, E : RichError> errorPart(x: T | E): E = null!!

fun <F> testNonErrorPart(f: F, other: F, e1: E1) {
    var a = nonErrorPart(f)
    a = nonErrorPart(other)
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
        a = <!ASSIGNMENT_TYPE_MISMATCH!>other<!>
    }
    a = <!ASSIGNMENT_TYPE_MISMATCH!>other<!>
    a = <!ASSIGNMENT_TYPE_MISMATCH!>e1<!>
    a <!ASSIGNMENT_TYPE_MISMATCH!>=<!> ""
    a = <!NULL_FOR_NONNULL_TYPE!>null<!>
}

fun <F> testErrorPart(f: F, other: F, e1: E1) {
    var a = errorPart(f)
    a = errorPart(other)
    if (other is E1) {
        a = other
    }
    if (other is E1?) {
        a = <!ASSIGNMENT_TYPE_MISMATCH!>other<!>
    }
    if (other is RichError) {
        a = other
    }
    if (other is String) {
        a = <!ASSIGNMENT_TYPE_MISMATCH!>other<!>
    }
    a = <!ASSIGNMENT_TYPE_MISMATCH!>other<!>
    a = <!ASSIGNMENT_TYPE_MISMATCH!>e1<!>
}

fun <F, G : F> testDependent(f: F, g: G) {
    var a = nonErrorPart(f)
    a = nonErrorPart(g)
    a = <!ASSIGNMENT_TYPE_MISMATCH!>g<!>
    if (g is String) {
        a = g
    }
    var b = errorPart(f)
    b = errorPart(g)
    b = <!ASSIGNMENT_TYPE_MISMATCH!>g<!>
    if (g is E1) {
        b = g
    }
}

fun <F : Any> testNotNull(f: F, n: F?) {
    var a = nonErrorPart(f)
    a = <!ASSIGNMENT_TYPE_MISMATCH!>nonErrorPart<!>(n)
    a = <!NULL_FOR_NONNULL_TYPE!>null<!>
    if (n is String?) {
        a = <!ASSIGNMENT_TYPE_MISMATCH!>n<!>
    }
    var b = nonErrorPart(n)
    b = nonErrorPart(f)
    b = null
    if (n is String?) {
        b = n
    }
}

/* GENERATED_FIR_TAGS: assignment, checkNotNullCall, classDeclaration, equalityExpression, functionDeclaration,
ifExpression, intersectionType, isExpression, localProperty, nullableType, propertyDeclaration, smartcast, stringLiteral,
typeConstraint, typeParameter */
