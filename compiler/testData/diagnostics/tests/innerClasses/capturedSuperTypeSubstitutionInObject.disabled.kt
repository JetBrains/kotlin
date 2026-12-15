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
    typealias TA = Inner
    val ta: TA? = null
    class SubTA : TA() {}

    fun body() {
        val x: Inner? = null
        val r = Inner::foo
        val t: TA? = null
        TA()
    }

    class Nested {
        val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
        class SubInner : Inner() {}
        inner class SubInner2 : Inner() {}
        val ta: TA? = null

        fun body() {
            val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            val r = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            val t: TA? = null
            TA()
        }

        companion object {
            val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            class SubInner : Inner() {}

            fun body() {
                val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
                val r = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            }
        }
    }
}

class C : A<String>() {
    val a: Inner? = null
    class SubInner : <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>Inner<!>() {}
    inner class SubInner2 : Inner() {}
    typealias TA = Inner
    val ta: TA? = null
    class SubTA : <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>TA<!>() {}
    inner class SubTA2 : TA() {}

    fun body() {
        val x: Inner? = null
        val r = Inner::foo
        val t: TA? = null
        TA()
    }

    class Nested {
        val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
        class SubInner : <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>Inner<!>() {}
        inner class SubInner2 : <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>Inner<!>() {}
        val ta: TA? = null

        fun body() {
            val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            val r = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            val t: TA? = null
            <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>TA<!>()
        }

        companion object {
            val a: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
            class SubInner : <!INACCESSIBLE_OUTER_CLASS_RECEIVER!>Inner<!>() {}

            fun body() {
                val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner?<!> = null
                val r = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            }
        }
    }
}

class D<R> : A<R>() {
    typealias TA = <!TYPEALIAS_EXPANSION_CAPTURES_OUTER_TYPE_PARAMETERS!>Inner<!>
}

/* GENERATED_FIR_TAGS: callableReference, classDeclaration, functionDeclaration, localProperty, nestedClass,
nullableType, objectDeclaration, propertyDeclaration, starProjection, typeAliasDeclaration, typeParameter */
