// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-82059
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

open class A<T> {
    inner class B
}

class X : A<String>() {
    inner class Y {
        val v: B = B()
    }
}

interface Inv<X>

class X15 : A<String>() { inner class Y { inner class Z { val v: B? = null } } }
class X20 : A<String>() { inner class Y { inner class Z : Inv<B> } }
class X16 : A<String>() { inner class Y { fun f() { class L { val v: B? = null } } } }

typealias AS = A<String>
class X17 : AS() { inner class Y { val v: B? = null } }

open class M : A<String>()
class X18 : M() { inner class Y { val v: B? = null } }

class X19<U> : A<U>() { inner class Y { val v: B? = null } }

open class A2<T> { inner class B<F> }
open class A3<T> { inner class B { inner class C; fun g() {} } }

class X21 : A2<String>() { inner class Y { val v: B<Int>? = null } }
class X22 : A3<String>() { inner class Y { val v: B.C? = null } }
class X23 : A3<String>() { inner class Y { val r = B::g } }

class X24 : A<String>() { fun f() { class L { val v: B? = null } } }
class X25 : A<String>() { val o = object { val v: B? = null } }
class X26 : A<String>() { fun f() { val o = object { val v: B? = null } } }

/* GENERATED_FIR_TAGS: classDeclaration, nullableType, propertyDeclaration, typeParameter */
