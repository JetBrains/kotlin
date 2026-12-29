// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

fun <TA : NonError?, EA : RichError> nonErrorPart(x: TA | EA): TA = null!!
fun <TB : NonError?, EB : RichError> errorPart(x: TB | EB): EB = null!!

fun <FC> testNonErrorPart(f: FC, other: FC, e1: E1) {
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

fun <FD> testErrorPart(f: FD, other: FD, e1: E1) {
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

fun <FE, G : FE> testDependent(f: FE, g: G) {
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

fun <FF : Any> testNotNull(f: FF, n: FF?) {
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
