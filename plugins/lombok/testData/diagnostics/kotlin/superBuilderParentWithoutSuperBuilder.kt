// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.Builder
import lombok.experimental.SuperBuilder

// Lombok requires every superclass of a `@SuperBuilder` class to be `@SuperBuilder` itself, reporting "cannot find
// symbol: class PlainBuilder" otherwise. Here the child builder can only extend nothing, so it has no parent
// setters, and the parent's constructor arguments come from the child's own builder fields.
// TODO: a dedicated diagnostic on the child's annotation may be preferable.
open class Plain(val a: String)

@SuperBuilder
class ChildOfPlain(a: String, val b: Int) : Plain(a)

// A `@Builder` parent is no better: its builder isn't self-typed, so the child builder can't extend it.
@Builder
open class WithRegularBuilder(val a: String)

@SuperBuilder
class ChildOfRegularBuilder(a: String, val b: Int) : WithRegularBuilder(a)

// Only the topmost classes may lack the annotation: a `@SuperBuilder` chain may start below them.
@SuperBuilder
open class StartsHere(a: String, val b: Int) : Plain(a)

@SuperBuilder
class ContinuesHere(a: String, b: Int, val c: Long) : StartsHere(a, b)

// A parent in the middle of a chain without the annotation breaks it.
open class Gap(a: String, b: Int) : StartsHere(a, b)

@SuperBuilder
class AfterGap(a: String, b: Int, val d: Double) : Gap(a, b)

fun test() {
    // The constructor parameter `a` is a field of the child builder itself.
    ChildOfPlain.builder().a("a").b(1).build()
    ChildOfRegularBuilder.builder().a("a").b(1).build()
    WithRegularBuilder.builder().a("a").<!UNRESOLVED_REFERENCE!>b<!>(1)

    ContinuesHere.builder().a("a").b(1).c(2L).build()
    val startsHereBuilder: StartsHere.StartsHereBuilder<*, *> = ContinuesHere.builder()

    AfterGap.builder().a("a").b(1).d(2.0).build()
    Gap.<!UNRESOLVED_REFERENCE!>builder<!>()
    val notAStartsHereBuilder: StartsHere.StartsHereBuilder<*, *> = <!INITIALIZER_TYPE_MISMATCH!>AfterGap.builder()<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, localProperty, primaryConstructor,
propertyDeclaration, starProjection, stringLiteral */
