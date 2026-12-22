// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92882
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

class Outer<S> {
    fun <T> test() {
        class Local
        class Generic<A> {
            inner class Inner<B>
        }

        fun returnType(): Local? = null
        fun parameter(x: Local) {}
        fun Local.receiver() {}
        fun <R : Local> bound() {}
        fun <R> generic(): Generic<R>? = null
        fun <R> inner(): Generic<String>.Inner<R>? = null
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, localClass, localFunction,
nullableType, typeConstraint, typeParameter */
