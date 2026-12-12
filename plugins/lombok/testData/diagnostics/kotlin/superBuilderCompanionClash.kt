// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// `builder()` goes into a companion object, and a nested class of that name leaves nowhere to put it.
@SuperBuilder
open class WithNestedCompanionClass(val id: Int) {
    class <!COMPANION_OBJECT_IS_NOT_GENERATED!>Companion<!>
}

@SuperBuilder
class ChildWithNestedCompanionClass(id: Int, val other: Int) : WithNestedCompanionClass(id) {
    class <!COMPANION_OBJECT_IS_NOT_GENERATED!>Companion<!>
}

// The builder class itself is still generated, so a subclass may extend it; only the parent's `builder()`
// is missing.
@SuperBuilder
class ChildOfParentWithoutCompanion(id: Int, val other: Int) : WithNestedCompanionClass(id)

// A hand-written `builder()` of the same signature clashes with the generated one.
@SuperBuilder
class <!LOMBOK_GENERATED_DECLARATION_CLASH!>WithOwnBuilderMethod<!>(val id: Int) {
    companion object {
        fun builder(): String = "mine"
    }
}

// A hand-written `builder()` with another signature is just an overload.
@SuperBuilder
class WithOwnBuilderOverload(val id: Int) {
    companion object {
        fun builder(id: Int): WithOwnBuilderOverload = WithOwnBuilderOverload(id)
    }
}

fun test() {
    WithNestedCompanionClass.<!UNRESOLVED_REFERENCE!>builder<!>()
    ChildWithNestedCompanionClass.<!UNRESOLVED_REFERENCE!>builder<!>()
    ChildOfParentWithoutCompanion.builder().id(1).other(2).build()
    WithOwnBuilderOverload.builder().id(1).build()
    WithOwnBuilderOverload.builder(1)
}

/* GENERATED_FIR_TAGS: classDeclaration, companionObject, functionDeclaration, integerLiteral, nestedClass,
objectDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
