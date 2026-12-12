// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

@SuperBuilder(builderMethodName = "create", buildMethodName = "make", setterPrefix = "with")
open class Renamed(val a: String)

@SuperBuilder
class ChildOfRenamed(a: String, val b: Int) : Renamed(a)

// No `toBuilder = true`.
@SuperBuilder
open class NoToBuilder(val a: String)

// `toBuilder = true` on the child only: Lombok requires it on the whole hierarchy, since the child's `toBuilder()`
// fills the parent fields through the parent's generated `$fillValuesFrom`.
// TODO: a dedicated diagnostic may be preferable.
@SuperBuilder(toBuilder = true)
class ToBuilderOnChildOnly(a: String, val b: Int) : NoToBuilder(a)

// An empty `builderMethodName` suppresses `builder()` altogether, as for `@Builder`.
@SuperBuilder(builderMethodName = "")
class NoBuilderMethod(val a: String)

fun test() {
    Renamed.<!UNRESOLVED_REFERENCE!>builder<!>()
    Renamed.create().<!UNRESOLVED_REFERENCE!>a<!>("a")
    Renamed.create().withA("a").<!UNRESOLVED_REFERENCE!>build<!>()
    Renamed.create().withA("a").make()

    // The child's own arguments are its own: default names, but the inherited setter keeps its prefix.
    ChildOfRenamed.<!UNRESOLVED_REFERENCE!>create<!>()
    ChildOfRenamed.builder().withA("a").b(1).build()
    ChildOfRenamed.builder().<!UNRESOLVED_REFERENCE!>a<!>("a")
    ChildOfRenamed.builder().<!UNRESOLVED_REFERENCE!>withB<!>(1)

    NoToBuilder.builder().a("a").build().<!UNRESOLVED_REFERENCE!>toBuilder<!>()

    NoBuilderMethod.<!UNRESOLVED_REFERENCE!>builder<!>()
    val builder: NoBuilderMethod.NoBuilderMethodBuilder<*, *>? = null
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, localProperty, nullableType,
primaryConstructor, propertyDeclaration, starProjection, stringLiteral */
