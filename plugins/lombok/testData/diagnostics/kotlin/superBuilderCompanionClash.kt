// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// `builder()` goes into a companion object, and a nested class of that name leaves nowhere to put it,
// as for `@Builder` (see `builderChecks_kotlin.kt`).
@SuperBuilder
open class <!COMPILER_PLUGIN_REDECLARATION!>WithNestedCompanionClass<!>(val id: Int) {
    class <!REDECLARATION!>Companion<!>
}

@SuperBuilder
class <!COMPILER_PLUGIN_REDECLARATION!>ChildWithNestedCompanionClass<!>(id: Int, val other: Int) : WithNestedCompanionClass(id) {
    class <!REDECLARATION!>Companion<!>
}

// The builder class itself is still generated, so a subclass may extend it; only the parent's `builder()`
// is missing.
@SuperBuilder
class ChildOfParentWithoutCompanion(id: Int, val other: Int) : WithNestedCompanionClass(id)

// A hand-written function named `builder` suppresses the generated one, whatever its signature, as in Lombok.
@SuperBuilder
class WithOwnBuilderMethod(val id: Int) {
    companion object {
        fun builder(): String = "mine"
    }
}

// So does one with another signature: it is no overload of the generated `builder()`.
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
    WithOwnBuilderOverload.<!NO_VALUE_FOR_PARAMETER!>builder<!>().<!FUNCTION_EXPECTED!>id<!>(1).<!UNRESOLVED_REFERENCE!>build<!>()
    WithOwnBuilderOverload.builder(1)
}

/* GENERATED_FIR_TAGS: classDeclaration, companionObject, functionDeclaration, integerLiteral, nestedClass,
objectDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
