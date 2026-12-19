// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +ContextParameters
// ISSUE: KT-92766

// MODULE: lib
// FILE: lib.kt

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

// MODULE: main(lib)
// FILE: main.kt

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

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionDeclarationWithContext, getter, integerLiteral,
nullableType, propertyDeclaration, propertyDeclarationWithContext, propertyWithExtensionReceiver, typeParameter */
