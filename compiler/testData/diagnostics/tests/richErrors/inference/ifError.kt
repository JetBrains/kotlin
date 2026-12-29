// RUN_PIPELINE_TILL: CODEGEN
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

fun <TC : NonError?, EC : RichError> (TC | EC).throwIfError(): TC = ifErrorNothing { it.throwError() }

fun foo(v: Child1 | Error1 | Error2) {
    val v2: Sealed = v.ifError { Child2() }
    val v3 = v.ifError { Child2() }
    val v4 = v.ifError { Child1() }
}

fun bar(v: Int | Error1 | Error2) {
    val v2: Int | Error3 = v.ifError { e ->
        when (e) {
            is Error1 -> Error3
            is Error2 -> e.throwError()
        }
    }

    val v3 = v.ifError { e ->
        when (e) {
            is Error1 -> Error3
            is Error2 -> 1
        }
    }

    val v4 = v.ifError { it }
}

fun baz(v: Int | Error1 | Error2): Int | Error1 | Error2 {
    val r = v.ifErrorNothing { return it }
    val r1: Int = v.ifErrorNothing { return it }
    return r
}

fun qux(v: Int | Error1 | Error2, s: String) {
    val a = v.throwIfError()
    val a1: Int = v.throwIfError()
    val b = s.throwIfError()
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, dnnType, funWithExtensionReceiver, functionDeclaration,
functionalType, integerLiteral, interfaceDeclaration, intersectionType, isExpression, lambdaLiteral, localProperty,
nullableType, objectDeclaration, propertyDeclaration, sealed, smartcast, typeConstraint, typeParameter, whenExpression,
whenWithSubject */
