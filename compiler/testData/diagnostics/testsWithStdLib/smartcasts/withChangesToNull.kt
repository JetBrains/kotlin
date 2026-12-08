// RUN_PIPELINE_TILL: FRONTEND
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92096
fun foo(y: String?) {
    var x: String? = ""
    if (x != null) {
        with(y?.let { x = null; it }) {
            this<!UNSAFE_CALL!>.<!>length
            <!SMARTCAST_IMPOSSIBLE!>x<!>.length
        }
        x<!UNSAFE_CALL!>.<!>length
    }
}

/* GENERATED_FIR_TAGS: assignment, equalityExpression, functionDeclaration, ifExpression, lambdaLiteral, localProperty,
nullableType, propertyDeclaration, safeCall, smartcast, stringLiteral, thisExpression */
