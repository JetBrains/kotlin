// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// ISSUE: KT-91946

fun test() {
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = Exception()<!>) { }
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = <!UNRESOLVED_REFERENCE!>unresolved<!>()<!>) { }
}

private fun makeException(message: String): Exception = Exception(message)

fun smartCastAfterElvisReturnInDefault(text: String?) {
    try {
        throw Exception()
    } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = makeException(text ?: return)<!>) {
        text.length
    }
}

fun assignmentInDefault(input: String?) {
    var text = input
    if (text != null) {
        try {
            throw Exception()
        } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = when {
            else -> {
                text = null
                Exception()
            }
        }<!>) {
            text<!UNSAFE_CALL!>.<!>length
        }
    }
}

fun capturedVar(input: String?) {
    var text: String? = input
    val change = { text = null }
    if (text != null) {
        try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = makeException(<!SMARTCAST_IMPOSSIBLE!>text<!>)<!>) { }
        <!SMARTCAST_IMPOSSIBLE!>text<!>.length
    }
    change()
}

private fun later(change: () -> Unit): Exception = Exception()

fun captureInDefault(input: String?) {
    var text: String? = input
    val keepNonNull = { text = "updated" }
    if (text != null) {
        try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = run {
            later { text = null }
            makeException(<!SMARTCAST_IMPOSSIBLE!>text<!>)
        }<!>) {
            <!SMARTCAST_IMPOSSIBLE!>text<!>.length
        }
        <!SMARTCAST_IMPOSSIBLE!>text<!>.length
    }
    keepNonNull()
}

fun smartCastFromOuter(text: Any) {
    if (text is String) {
        try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = makeException(text)<!>) { }
    }
}

fun returnValueFromOuterLambda(): String = run {
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = return@run <!RETURN_TYPE_MISMATCH!>1<!><!>) { }
    "x"
}

fun smartCastInDefault(text: Any) {
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception =
        if (text is String) makeException(text) else Exception()<!>
    ) { }
}

fun lambdaBeforeAssignmentInDefault(input: String?) {
    var text: String? = input
    if (text != null) {
        val read = { <!SMARTCAST_IMPOSSIBLE!>text<!>.length }
        try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = run { text = null; Exception() }<!>) {}
        read()
    }
}

fun captureAfterDefault(input: String?) {
    var text: String? = input
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = run { text = null; Exception() }<!>) {}
    val keepNonNull = { text = "updated" }
    if (text != null) text.length
    keepNonNull()
}

private fun takeException(value: Exception) {}

fun defaultValueDoesNotAlias(input: Throwable) {
    val isException = input is Exception
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE, THROWABLE_TYPE_MISMATCH!>e: Boolean = isException<!>) {
        if (e) takeException(<!ARGUMENT_TYPE_MISMATCH!>input<!>)
    }
}

private fun <T : Throwable> create(): T = throw Exception()

fun expectedTypeInDefault() {
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = create()<!>) {}
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE, THROWABLE_TYPE_MISMATCH!>e: (Int) -> Int = { it }<!>) {}
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = run { <!RETURN_TYPE_MISMATCH!>"string"<!> }<!>) {}
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception <!INITIALIZER_TYPE_MISMATCH!>=<!> "string"<!>) {}
}

fun builderInferenceInDefault() {
    val list = buildList {
        add("")
        try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = run { add(1); Exception() }<!>) {}
    }
    val strings: List<String> = <!INITIALIZER_TYPE_MISMATCH!>list<!>
}

fun catchParameterKeepsDeclaredType(input: Throwable) {
    if (input is Exception) {
        try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Throwable = input<!>) {
            takeException(<!ARGUMENT_TYPE_MISMATCH!>e<!>)
        }
    }
}

annotation class Ann(val value: String)

fun Any.receiverCast() {
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception <!INITIALIZER_TYPE_MISMATCH!>=<!> this as String<!>) {
        length
    }
}

fun Any.receiverCastWithAnnotation() {
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>@Ann("") e: Exception <!INITIALIZER_TYPE_MISMATCH!>=<!> this as String<!>) {
        length
    }
}

fun defaultReturningLambda() = run outer@{
    try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = return@outer { <!UNRESOLVED_REFERENCE!>missing<!>() }<!>) {}
    "ok"
}

/* GENERATED_FIR_TAGS: assignment, equalityExpression, functionDeclaration, functionalType, ifExpression, isExpression,
lambdaLiteral, localProperty, nullableType, propertyDeclaration, smartcast, stringLiteral, tryExpression */
