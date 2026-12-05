// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-84869
class S<in W: CharSequence> {
    open inner class P
    companion object {
        fun S<CharSequence>.foo() = object : <!OUTER_CLASS_ARGUMENTS_REQUIRED!>P<!>() {}
    }
}

/* GENERATED_FIR_TAGS: anonymousObjectExpression, classDeclaration, funWithExtensionReceiver, functionDeclaration, in,
lambdaLiteral, localProperty, objectDeclaration, propertyDeclaration, typeConstraint, typeParameter */
