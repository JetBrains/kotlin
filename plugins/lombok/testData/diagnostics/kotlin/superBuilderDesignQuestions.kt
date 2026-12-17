// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149
// WITH_STDLIB

import lombok.experimental.SuperBuilder

// Cases whose intended behavior is not decided yet. The markers record the current behavior.

// 1. A subclass parameter without `val` takes its value from the superclass builder field of the same name,
// whatever the types are: `build()` passes the `String` set by `a("1")` as the `Int` parameter `a`, which fails
// at run time with `ClassCastException`.
// TODO: report a mismatch of the parameter type and the inherited builder field type?
@SuperBuilder
open class StringParent(val a: String)

@SuperBuilder
class IntChild(a: Int, val b: Int) : StringParent(a.toString())

// 2. `toBuilder = true` on a concrete superclass only: `toBuilder()` of a subclass instance is the inherited one,
// which builds a `ToBuilderParent`, silently losing the subclass and its fields. Lombok requires `toBuilder = true`
// on the whole hierarchy (the subclass builder misses `$fillValuesFrom` otherwise).
// TODO: report the missing `toBuilder = true` on the subclass?
@SuperBuilder(toBuilder = true)
open class ToBuilderParent(val a: String)

@SuperBuilder
class NoToBuilderChild(a: String, val b: Int) : ToBuilderParent(a)

// 3. A mutable body property is a field of a `@Builder`, set after construction, but not of a `@SuperBuilder`.
// TODO: support body properties (the subclass `build()` has to set those of the superclasses too)?
@SuperBuilder
open class WithBodyProperty(val a: String) {
    var <!BUILDER_PROPERTY_NOT_INCLUDED!>note<!>: String = "none"
}

// 4. A subclass primary constructor may pass anything to the superclass constructor: the superclass builder field
// `a` is set, but `build()` passes `a.uppercase()`, not `a`, up to the superclass, so `ToUpper.builder().a("x")`
// builds an instance with `a == "X"`. A Java subclass compiled by Lombok can't do that: it calls `super(b)`.
@SuperBuilder
class ToUpper(a: String, val b: Int) : StringParent(a.uppercase())

fun test() {
    IntChild.builder().a("1").b(2).build()
    NoToBuilderChild.builder().a("a").b(1).build().toBuilder().build()
    WithBodyProperty.builder().a("a").<!UNRESOLVED_REFERENCE!>note<!>("n").build()
    ToUpper.builder().a("x").b(1).build()
}

/* GENERATED_FIR_TAGS: capturedType, classDeclaration, functionDeclaration, integerLiteral, primaryConstructor,
propertyDeclaration, starProjection, stringLiteral */
