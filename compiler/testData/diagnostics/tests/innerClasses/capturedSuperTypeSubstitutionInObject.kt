// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing
abstract class A<X> {
    open inner class Inner {
        fun foo() {}
    }
}

object B : A<String>() {
    val a: Inner? = null
    class SubInner : Inner() {}
    <!WRONG_MODIFIER_CONTAINING_DECLARATION!>inner<!> class SubInner2 : Inner() {}

    class Nested {
        val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
        class SubInner : Inner() {}
        inner class SubInner2 : Inner() {}

        companion object {
            val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            class SubInner : Inner() {}
        }
    }
}

class C : A<String>() {
    val a: Inner? = null
    class SubInner : <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>() {}
    inner class SubInner2 : Inner() {}

    class Nested {
        val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
        class SubInner : <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>() {}
        inner class SubInner2 : <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>() {}

        companion object {
            val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            class SubInner : <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>() {}
        }
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nestedClass, nullableType, objectDeclaration,
propertyDeclaration, typeParameter */
