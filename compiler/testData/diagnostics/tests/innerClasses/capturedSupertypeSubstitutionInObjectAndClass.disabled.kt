// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

abstract class C<T> {
    open inner class I
}

object D : C<String>() {
    class E : C<String>() {
        companion object {
            fun test() {
                val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>I<!> = I()
                <!OUTER_CLASS_ARGUMENTS_REQUIRED!>I<!>::toString
            }
        }
    }

    class F {
        companion object {
            fun test() {
                val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>I<!> = I()
                <!OUTER_CLASS_ARGUMENTS_REQUIRED!>I<!>::toString
            }
        }
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, nestedClass, nullableType,
objectDeclaration, propertyDeclaration, typeParameter */
