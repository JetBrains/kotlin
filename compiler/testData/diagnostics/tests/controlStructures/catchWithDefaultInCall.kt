// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// ISSUE: KT-91946
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92098

private fun take2(value: Unit, length: Int) {}

fun defaultLambdaInCall(b: Boolean, input: String?) {
    var text: String? = input
    if (text != null) {
        take2(
            try {} catch (<!CATCH_PARAMETER_WITH_DEFAULT_VALUE!>e: Exception = if (b) run {
                text = null
                Exception()
            } else Exception()<!>) {},
            <!SMARTCAST_IMPOSSIBLE!>text<!>.length
        )
    }
}

/* GENERATED_FIR_TAGS: assignment, equalityExpression, functionDeclaration, ifExpression, lambdaLiteral, localProperty,
nullableType, propertyDeclaration, smartcast, tryExpression */
