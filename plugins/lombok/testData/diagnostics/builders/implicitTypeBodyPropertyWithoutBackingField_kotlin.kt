// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-90508
// WITH_STDLIB
import lombok.Builder
import kotlin.properties.Delegates

@Builder
class Entity {
    var <!BUILDER_PROPERTY_NOT_INCLUDED!>explicitDelegated<!>: Int by Delegates.notNull()

    // Implicit type, error should be reported
    var <!BUILDER_PROPERTY_NOT_INCLUDED_ERROR!>implicitDelegated<!> by Delegates.notNull<Int>()

    var <!BUILDER_PROPERTY_NOT_INCLUDED!>explicitAccessors<!>: Int
        get() = 1
        set(value) {}

    // Implicit type, error should be reported
    var <!BUILDER_PROPERTY_NOT_INCLUDED_ERROR!>implicitAccessors<!>
        get() = 1
        set(value) {}
}

fun usage() {
    Entity.builder()
        .<!LOMBOK_RESOLVED_TO_EXCLUDED_BUILDER_SETTER!>explicitDelegated<!>(1)
        .<!UNRESOLVED_REFERENCE!>implicitDelegated<!>(2)
        .explicitAccessors(3)
        .implicitAccessors(4)
        .build()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, getter, integerLiteral, nullableType, propertyDeclaration,
propertyDelegate, setter */
