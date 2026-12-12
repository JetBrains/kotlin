// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-82059
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

open class A<T> {
    inner class B
}

class X : A<String>() {
    inner class Y {
        val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B<!> = B()
    }
}

interface Inv<X>

class X15 : A<String>() { inner class Y { inner class Z { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } } }
class X20 : A<String>() { inner class Y { inner class Z : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>B<!>> } }
class X16 : A<String>() { inner class Y { fun f() { class L { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } } } }

typealias AS = A<String>
class X17 : AS() { inner class Y { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } }

open class M : A<String>()
class X18 : M() { inner class Y { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } }

class X19<U> : A<U>() { inner class Y { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } }

open class A2<T> { inner class B<F> }
open class A3<T> { inner class B { inner class C; fun g() {} } }

class X21 : A2<String>() { inner class Y { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B<Int>?<!> = null } }
class X22 : A3<String>() { inner class Y { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B.C?<!> = null } }
class X23 : A3<String>() { inner class Y { val r = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B<!>::g } }

class X24 : A<String>() { fun f() { class L { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } } }
class X25 : A<String>() { val o = object { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } }
class X26 : A<String>() { fun f() { val o = object { val v: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>B?<!> = null } } }

/* GENERATED_FIR_TAGS: classDeclaration, nullableType, propertyDeclaration, typeParameter */
