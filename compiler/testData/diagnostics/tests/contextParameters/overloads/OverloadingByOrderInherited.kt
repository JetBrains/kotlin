// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextParameters

// The declared overloads conflict with the inherited ones in both cases, but it's only reported if the superinterface is generic.

interface Base {
    context(_: Int, _: String) fun foo()

    context(_: Int, _: String) val bar: Int
}

interface DerivedFromBase : Base {
    context(_: String, _: Int) fun foo()

    context(_: String, _: Int) val bar: Int
}

interface GenericBase<T> {
    context(_: Int, _: String) fun foo(t: T)

    context(_: Int, _: String) val T.bar: Int
}

interface <!CONFLICTING_OVERLOADS, REDECLARATION!>DerivedFromGenericBase<!> : GenericBase<Boolean> {
    context(_: String, _: Int) <!CONFLICTING_OVERLOADS!>fun foo(t: Boolean)<!>

    context(_: String, _: Int) val Boolean.<!REDECLARATION!>bar<!>: Int
}

/* GENERATED_FIR_TAGS: functionDeclaration, functionDeclarationWithContext, interfaceDeclaration, nullableType,
propertyDeclaration, propertyDeclarationWithContext, propertyWithExtensionReceiver, typeParameter */
