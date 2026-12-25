// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +ContextParameters
// ISSUE: KT-92766

// FILE: base.kt

open class ContextualFirst {
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo()<!> {}
    fun foo() {}

    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>val Int.bar: Int<!> get() = 1
    val Int.bar: Int get() = 1
}

open class ContextualLast {
    fun baz() {}
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun baz()<!> {}

    val Int.qux: Int get() = 1
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>val Int.qux: Int<!> get() = 1
}

open class Generic<T> {
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(t: T)<!> {}
    fun foo(t: T) {}
}

open class GenericContextual<T> {
    context(_: String) fun foo(t: T) {}
}

interface Delegate {
    val Int.quux: Int
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>val Int.quux: Int<!>
}

open class GenericWithoutContext<T> {
    fun foo(t: T) {}
}

open class GenericContextualLast<T> {
    fun foo(t: T) {}
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(t: T)<!> {}
}

// The overloads only conflict in a derived class that substitutes both type parameters with the same type.
open class Collapsing<T, R> {
    fun foo(t: T) {}
    context(_: String) fun foo(r: R) {}
}

// FILE: derived.kt

class DerivedFromContextualFirst : ContextualFirst() {
    fun foo(x: Int) {}
    val String.bar: Int get() = 1
}

class DerivedFromContextualLast : ContextualLast() {
    fun baz(x: Int) {}
    val String.qux: Int get() = 1
}

class <!CONTEXTUAL_OVERLOAD_SHADOWED!>DerivedFromGeneric<!> : Generic<String>() {
    fun foo() {}
}

class <!CONTEXTUAL_OVERLOAD_SHADOWED!>ShadowingInherited<!> : GenericContextual<String>() {
    fun foo(s: String) {}
}

class ShadowedInDerived : ContextualFirst() {
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(x: Int)<!> {}
    fun foo(x: Int) {}
}

class <!CONTEXTUAL_OVERLOAD_SHADOWED!>Delegating(d: Delegate)<!> : Delegate by d {
    val String.quux: Int get() = 1
}

class ShadowedByInherited : GenericWithoutContext<String>() {
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(s: String)<!> {}
}

class <!CONTEXTUAL_OVERLOAD_SHADOWED!>DerivedFromCollapsing<!> : Collapsing<String, String>() {
    fun foo() {}
}

// FILE: anonymousObjectsAndEnumEntries.kt

val inheritingObject = <!CONTEXTUAL_OVERLOAD_SHADOWED!>object<!> : GenericContextualLast<String>() {
    fun foo() {}
}

val declaringObject = <!CONTEXTUAL_OVERLOAD_SHADOWED!>object<!> : GenericContextualLast<String>() {
    fun foo(x: Int, y: Int) {}
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(x: Int, y: Int)<!> {}
}

enum class EnumWithContextualLast {
    Inheriting {
        fun foo(x: Int) {}
    },
    Declaring {
        fun foo(x: Int) {}
        context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo(x: Int)<!> {}
    };

    fun foo() {}
    context(_: String) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun foo()<!> {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionDeclarationWithContext, getter,
inheritanceDelegation, integerLiteral, interfaceDeclaration, nullableType, primaryConstructor, propertyDeclaration,
propertyDeclarationWithContext, propertyWithExtensionReceiver, typeParameter */
