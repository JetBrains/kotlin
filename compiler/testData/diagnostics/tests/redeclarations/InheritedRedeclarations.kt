// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92766

// FILE: base.kt

open class Base {
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}

    val Int.<!REDECLARATION!>bar<!>: Int get() = 1
    val Int.<!REDECLARATION!>bar<!>: Int get() = 1
}

open class Generic<T> {
    <!CONFLICTING_OVERLOADS!>fun foo(t: T)<!> {}
    <!CONFLICTING_OVERLOADS!>fun foo(t: T)<!> {}

    val T.<!REDECLARATION!>bar<!>: Int get() = 1
    val T.<!REDECLARATION!>bar<!>: Int get() = 1
}

// The overloads only conflict in a derived class that substitutes both type parameters with the same type.
open class Collapsing<T, R> {
    fun foo(t: T) {}
    fun foo(r: R) {}
}

// FILE: derived.kt

class DerivedFromBase : Base() {
    fun fo<!CONFLICTING_OVERLOADS!>o(x: Int)<!> {}
    <!CONFLICTING_OVERLOADS!>val Strin<!>g.bar: Int get() <!REDECLARATION!>= 1<!>
}

class <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS, REDECLARATION, REDECLARATION!>DerivedFromGeneric<!><!REDECLARATION!> : <!>Generic<String>() {
    fun foo() {}
    val Int.bar: Int get() = 1
}

class <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>DerivedFromCollapsing<!> : Collapsing<String, String>() {
    fun foo() {}
}

class DerivedFromCollapsingWithoutDeclaredFoo : Collapsing<String, String>()

class DerivedFromNotCollapsing : Collapsing<String, Int>() {
    fun foo() {}
}

val anonymousObject = <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>object<!> : Generic<String>() {
    fun foo() {}
}

class WithNestedClass {
    class Nested {
        <!CONFLICTING_OVERLOADS!>constructor(x: Int)<!>
        <!CONFLICTING_OVERLOADS!>constructor(x: Int)<!>
    }
}

// FILE: sameFile.kt

open class SameFileBase {
    <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>fun foo()<!> {}
    <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>fun foo()<!> {}
}

class SameFileDerived : SameFileBase() {
    fun foo(x: Int) {}
}

enum class EnumWithConflict {
    Entry {
        fun foo(x: Int) {}
    };

    <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>fun foo()<!> {}
    <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>fun foo()<!> {}
}

// FILE: redeclaredClass.kt

class <!CLASSIFIER_REDECLARATION!>Redeclared<!> {
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}
}

class <!CLASSIFIER_REDECLARATION!>Redeclared<!> {
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}
    <!CONFLICTING_OVERLOADS!>fun foo()<!> {}
}

/* GENERATED_FIR_TAGS: anonymousObjectExpression, classDeclaration, enumDeclaration, enumEntry, functionDeclaration,
getter, integerLiteral, nestedClass, nullableType, propertyDeclaration, propertyWithExtensionReceiver,
secondaryConstructor, typeParameter */
