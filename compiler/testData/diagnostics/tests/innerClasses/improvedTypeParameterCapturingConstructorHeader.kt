// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-82059
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

open class A<T>(r: Any?) {
    constructor() : this(null)

    inner class Inner {
        fun foo() {}
    }
}

class C1(val r: Any = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo) : A<String>()
class C2 : A<String> {
    constructor(r: Any = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>::foo) : super()
}
class C3 : A<String>(Inner::foo)
class C4 : A<String> {
    constructor() : super(Inner::foo)
}
class C5(val x: Inner?) : A<String>()
class C6 : A<String> {
    constructor(x: Inner?) : super()
}
object O : A<String>(Inner::foo)

annotation class Tag<X>
class OuterAnn<T> {
    inner class Inner
    @Tag<<!OUTER_CLASS_ARGUMENTS_REQUIRED, OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>> class Nested1
    @Tag<<!UNRESOLVED_REFERENCE, UNRESOLVED_REFERENCE!>T<!>> class Nested2
}

/* GENERATED_FIR_TAGS: callableReference, classDeclaration, functionDeclaration, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, secondaryConstructor, typeParameter */
