// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error object E1
error object E2

// The first component of the union is not a type variable of the call, and it might hold rich errors itself

class Box<T>(val value: T) {
    fun <EA : RichError> errorsOf(x: <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>T | EA<!>): EA = null!!

    fun <GB : T> test(g: GB, tOrE1: T | E1) {
        <!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(value)
        <!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(g)
        errorsOf(E1)
        errorsOf(tOrE1)
    }
}

class BoundedBox<H : String | E1>(val h: H) {
    fun <EC : RichError> errorsOf(x: <!MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR!>H | EC<!>): EC = null!!

    fun <GD : H> test(g: GD, hOrE2: H | E2) {
        <!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(h)
        <!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(g)
        errorsOf(E1)
        errorsOf(E2)
        errorsOf(hOrE2)
        <!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(<!ARGUMENT_TYPE_MISMATCH!>""<!>)
    }
}

fun testSubstituted(anyBox: Box<Any?>, stringBox: Box<String>, unionBox: Box<String | E1>, errorBox: Box<E1>) {
    anyBox.<!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(E1)
    stringBox.errorsOf(E1)
    unionBox.<!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(E1)
    unionBox.errorsOf(E2)
    errorBox.<!CANNOT_INFER_PARAMETER_TYPE!>errorsOf<!>(E1)
    errorBox.errorsOf(E2)
}

fun <EE : RichError> anyFirst(x: Any | EE): EE = null!!
fun <EF : RichError> nullableAnyFirst(x: Any? | EF): EF = null!!

fun testAny(any: Any, stringOrE1: String | E1) {
    <!CANNOT_INFER_PARAMETER_TYPE!>anyFirst<!>(E1)
    <!CANNOT_INFER_PARAMETER_TYPE!>anyFirst<!>("")
    <!CANNOT_INFER_PARAMETER_TYPE!>anyFirst<!>(any)
    <!CANNOT_INFER_PARAMETER_TYPE!>anyFirst<!>(stringOrE1)
    <!CANNOT_INFER_PARAMETER_TYPE!>nullableAnyFirst<!>(E1)
    <!CANNOT_INFER_PARAMETER_TYPE!>nullableAnyFirst<!>(null)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, stringLiteral, typeConstraint, typeParameter */
