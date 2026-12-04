// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91946

fun test() {
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = Exception()<!>) { }
    try { } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = <!UNRESOLVED_REFERENCE!>unresolved<!>()<!>) { }
}

private fun makeException(message: String): Exception = Exception(message)

fun defaultValueDoesNotSmartCast(text: String?) {
    try {
        throw Exception()
    } catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = makeException(text ?: return)<!>) {
        text<!UNSAFE_CALL!>.<!>length
    }
}

fun defaultValueDoesNotAssign(input: String?) {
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
            text.length
        }
    }
}

/* GENERATED_FIR_TAGS: assignment, elvisExpression, equalityExpression, functionDeclaration, ifExpression, localProperty,
nullableType, propertyDeclaration, smartcast, tryExpression, whenExpression */
