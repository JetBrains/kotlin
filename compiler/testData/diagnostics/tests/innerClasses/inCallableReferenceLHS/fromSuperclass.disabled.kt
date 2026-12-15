// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-66344
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

abstract class A<X> {
    inner class Inner {
        fun foo() {}
        val bar: Int = 42
    }
    fun baz() {
    }
}

object B : A<String>() {
    val refFoo: Inner.() -> Unit = Inner::foo
    val refBar: Inner.() -> Int = Inner::bar
    val kRefFoo = Inner::foo
    val kRefBar = Inner::bar
    val refIncorrect: Inner.() -> Unit = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
    val kRefIncorrect = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo

    class Nested {
        val refFoo: A<String>.Inner.() -> Unit = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
        val refFoo2: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>.() -> Unit = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
        val refBar: A<String>.Inner.() -> Int = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
        val kRefFoo = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
        val kRefBar = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
        val refIncorrect: A<*>.Inner.() -> Unit = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
        val kRefIncorrect = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo

        companion object {
            val refFoo: A<String>.Inner.() -> Unit = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            val refFoo2: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>.() -> Unit = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            val refBar: A<String>.Inner.() -> Int = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
            val kRefFoo = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
            val kRefBar = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
            val refIncorrect: A<*>.Inner.() -> Unit = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
            val kRefIncorrect = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
        }
    }
}

class C : A<String>() {
    val refFoo: Inner.() -> Unit = Inner::foo
    val refBar: Inner.() -> Int = Inner::bar
    val kRefFoo = Inner::foo
    val kRefBar = Inner::bar
    val refIncorrect: Inner.() -> Unit = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
    val kRefIncorrect = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo

    class Nested {
        val refFoo: A<String>.Inner.() -> Unit = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
        val refBar: A<String>.Inner.() -> Int = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
        val kRefFoo = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo
        val kRefBar = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::bar
        val refIncorrect: A<*>.Inner.() -> Unit = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
        val kRefIncorrect = <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>A<!>.Inner::foo
    }
}

/* GENERATED_FIR_TAGS: callableReference, classDeclaration, functionDeclaration, functionalType, inner, integerLiteral,
nullableType, objectDeclaration, propertyDeclaration, starProjection, typeParameter, typeWithExtension */
