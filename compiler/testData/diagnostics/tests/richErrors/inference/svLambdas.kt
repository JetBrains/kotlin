// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
error class E1
error class E2
error class E3

fun <R> myRun(block: () -> R): R = block()
fun <P, R> myLet(p: P, block: (P) -> R): R = block(p)
fun <R> runOrError(block: () -> R): R | E3 = block()
fun <R> runTwice(a: () -> R, b: () -> R): R = a()
fun <R> runWithDefault(default: R, block: () -> R): R = block()
fun <T, R> (T | E1).mapOrE1(block: (T) -> R): R | E1 = null!!
fun <T : NonError?, E : RichError, R> (T | E).mapNonError(block: (T) -> R): <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>R | E<!> = null!!
fun <T, E : RichError, R> <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>(T | E)<!>.mapUnbounded(block: (T) -> R): <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>R | E<!> = null!!
fun <T> consume(x: T, block: (T) -> Unit) {}

fun testDifferentErrorsOnPaths(i: Int, s: String, e1: E1, e2: E2, u1: String | E1) {
    val a = myRun {
        if (i == 0) return@myRun e1
        if (i == 1) return@myRun e2
        s
    }
    val a1: String | E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>myRun<!> {
        if (i == 0) return@myRun e1
        if (i == 1) return@myRun e2
        s
    }
    val b = myRun {
        if (i == 0) return@myRun e1
        e2
    }
    val c = myRun {
        if (i == 0) return@myRun u1
        if (i == 1) return@myRun e2
        null
    }
    val d = runOrError {
        if (i == 0) return@runOrError e1
        s
    }
    val f = runOrError { E3() }
    val g = runTwice({ s }, { e1 })
    val h = runTwice({ u1 }, { e2 })
    val j = runWithDefault(s) { e1 }
    val k = runWithDefault(e1) { if (i == 0) e2 else s }
}

fun testNested(i: Int, s: String, e1: E1, e2: E2, u1: String | E1) {
    val a = myRun {
        myRun {
            if (i == 0) return@myRun e1
            s
        }
    }
    val b = myRun {
        if (i == 0) return@myRun e2
        myRun {
            if (i == 1) return@myRun e1
            s
        }
    }
    val c = <!TYPE_MISMATCH!>myRun { myLet(u1) { it } }<!>
}

fun testMap(i: Int, s: String, e2: E2, u1: String | E1, u12: String | E1 | E2) {
    val a = u1.<!CANNOT_INFER_PARAMETER_TYPE!>mapOrE1<!> { it.<!UNRESOLVED_REFERENCE!>length<!> }
    val b = u1.mapOrE1 { if (i == 0) e2 else it.<!UNRESOLVED_REFERENCE!>length<!> }
    val c = u12.mapOrE1 { it }
    val d = s.mapOrE1 { it.length }

    val f = u1<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>mapNonError<!> { it.length }
    val g = u12<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>mapNonError<!> { it.length }
    val h = u12<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>mapNonError<!> { if (i == 0) E3() else it.length }
    val j = s.<!CANNOT_INFER_PARAMETER_TYPE!>mapNonError<!> { it.length }

    val k = u1.<!CANNOT_INFER_PARAMETER_TYPE!>mapUnbounded<!> { it }
    val l = u12.<!CANNOT_INFER_PARAMETER_TYPE!>mapUnbounded<!> { it }
}

fun testConsume(u1: String | E1, e1: E1, s: String) {
    consume(u1) { val x: String | E1 = it }
    consume(e1) { val x: E1 = it }
    consume(u1) { x: Any? -> }
    consume(s) { <!EXPECTED_PARAMETER_TYPE_MISMATCH!>x: String | E1<!> -> }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, funWithExtensionReceiver,
functionDeclaration, functionalType, ifExpression, integerLiteral, lambdaLiteral, localProperty, nullableType,
propertyDeclaration, typeConstraint, typeParameter */
