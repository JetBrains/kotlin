// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
sealed interface Sealed
class Child1 : Sealed
class Child2 : Sealed

error object Error1
error object Error2
error object Error3

inline fun <TA : R, R : NonError?, EA : RichError, ER : RichError> (TA | EA).ifError(onError: (EA) -> (R | ER)): R | ER = null!!

inline fun <TB : NonError?, EB : RichError> (TB | EB).ifErrorNothing(onError: (EB) -> Nothing): TB = null!!

fun RichError.throwError(): Nothing = null!!

fun <TC : NonError?, EC : RichError> (TC | EC).throwIfError(): TC = <!CANNOT_INFER_PARAMETER_TYPE, UNSAFE_CALL!>ifErrorNothing<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ it.throwError() }<!>

fun foo(v: Child1 | Error1 | Error2) {
    val v2: Sealed = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>ifError<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ Child2() }<!>
    val v3 = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>ifError<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ Child2() }<!>
    val v4 = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>ifError<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ Child1() }<!>
}

fun bar(v: Int | Error1 | Error2) {
    val v2: Int | Error3 = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>ifError<!> { <!CANNOT_INFER_PARAMETER_TYPE!>e<!> ->
        when (e) {
            is Error1 -> Error3
            is Error2 -> e.throwError()
        }
    }

    val v3 = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>ifError<!> { <!CANNOT_INFER_PARAMETER_TYPE!>e<!> ->
        when (e) {
            is Error1 -> Error3
            is Error2 -> 1
        }
    }

    val v4 = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>ifError<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ it }<!>
}

fun baz(v: Int | Error1 | Error2): Int | Error1 | Error2 {
    val r = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>ifErrorNothing<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ return it }<!>
    val r1: Int = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>ifErrorNothing<!> <!CANNOT_INFER_PARAMETER_TYPE!>{ return it }<!>
    return r
}

fun qux(v: Int | Error1 | Error2, s: String) {
    val a = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>throwIfError<!>()
    val a1: Int = v<!UNSAFE_CALL!>.<!><!CANNOT_INFER_PARAMETER_TYPE!>throwIfError<!>()
    val b = s.<!CANNOT_INFER_PARAMETER_TYPE!>throwIfError<!>()
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, dnnType, funWithExtensionReceiver, functionDeclaration,
functionalType, integerLiteral, interfaceDeclaration, intersectionType, isExpression, lambdaLiteral, localProperty,
nullableType, objectDeclaration, propertyDeclaration, sealed, smartcast, typeConstraint, typeParameter, whenExpression,
whenWithSubject */
