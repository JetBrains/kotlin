// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error object NoSuchElement
error object NotPresent
error object InvalidFormat

fun <TA> List<TA>.firstOrError(): TA | NoSuchElement = null!!

fun <K, VB> Map<K, VB>.getOrError(key: K): VB | NotPresent = null!!

fun String.toIntOrError(): Int | InvalidFormat = null!!

fun <M> materialize(): M = null!!

fun <TC> id(x: TC): TC = x

fun <S> select(vararg x: S): S = null!!

fun <ED : RichError> widen(e: ED): String | ED | InvalidFormat | NotPresent = null!!

fun <TE : NonError?, EE : RichError> wrap(t: TE, e: EE): TE | EE = null!!

fun testFirstOrError(strings: List<String>, anys: List<Any>, unions: List<Int | NoSuchElement>, errors: List<InvalidFormat>) {
    val a = strings.firstOrError()
    val a1: String | NoSuchElement = strings.firstOrError()
    val a2: CharSequence | NoSuchElement = strings.firstOrError()
    val a3: String = strings.<!INITIALIZER_TYPE_MISMATCH!>firstOrError<!>()

    val b = anys.firstOrError()
    val c = unions.firstOrError()
    val c1: Int | NoSuchElement = unions.firstOrError()

    val d = errors.firstOrError()
    val d1: InvalidFormat | NoSuchElement = errors.firstOrError()
}

fun <VF> testFirstOrErrorWithTypeParameter(vs: List<VF>) {
    val a = vs.firstOrError()
    val a1: VF | NoSuchElement = vs.firstOrError()
}

fun testGetOrError(map: Map<String, Int>, nested: Map<String, Int | InvalidFormat>) {
    val a = map.getOrError("")
    val a1: Int | NotPresent = map.getOrError("")

    val b = nested.getOrError("")
    val b1: Int | InvalidFormat | NotPresent = nested.getOrError("")
}

fun testNestedCalls(strings: List<String>) {
    val a = id(strings.firstOrError())
    val a1: String | NoSuchElement = id(strings.firstOrError())

    val b = id("".toIntOrError())
}

fun testMaterialize() {
    val a: String | NoSuchElement = <!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()
    val b: NoSuchElement | NotPresent = <!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()
    val c: String | NoSuchElement = <!CANNOT_INFER_PARAMETER_TYPE!>id<!>(<!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>())
}

// The unions are the same whether they come from the substitution of type variables or from the common supertype
fun <F : InvalidFormat | NotPresent> testNormalization(
    richError: RichError, nonError: NonError, s: String, invalidFormat: InvalidFormat, notPresent: NotPresent, f: F,
) {
    // String | RichError
    val a = widen(richError)
    val a1 = select(s, richError, invalidFormat)

    // Any
    val b = wrap(nonError, richError)
    val b1 = select(nonError, richError)

    // String | InvalidFormat | NotPresent
    val c = <!CANNOT_INFER_PARAMETER_TYPE!>widen<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    val c1 = select(s, f, invalidFormat, notPresent)
}

fun testWhen(strings: List<String>): Int {
    return when (val x = strings.firstOrError()) {
        is String -> x.length
        is NoSuchElement -> 0
    }
}

/* GENERATED_FIR_TAGS: checkNotNullCall, funWithExtensionReceiver, functionDeclaration, integerLiteral, isExpression,
localProperty, nullableType, objectDeclaration, propertyDeclaration, smartcast, stringLiteral, typeConstraint,
typeParameter, vararg, whenExpression, whenWithSubject */
