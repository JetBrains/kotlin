// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.Builder
import lombok.experimental.SuperBuilder

// With both annotations on one class, `@SuperBuilder` wins and `@Builder` generates nothing, as for a Java class
// (see `box/builders/builderAndSuperBuilderAtTheSameTime.kt`): the builder is the self-typed one.
// TODO: Lombok itself reports a clash for this shape; a diagnostic on `@Builder` may be preferable.
@Builder
@SuperBuilder
open class Both(val a: String)

@SuperBuilder
class ChildOfBoth(a: String, val b: Int) : Both(a)

// The arguments of the losing `@Builder` change nothing.
@Builder(builderMethodName = "otherBuilder", builderClassName = "OtherBuilder")
@SuperBuilder
class BothWithArguments(val a: String)

fun test() {
    val builder: Both.BothBuilder<*, *> = Both.builder()
    builder.a("a").build()
    ChildOfBoth.builder().a("a").b(1).build()

    BothWithArguments.builder().a("a").build()
    BothWithArguments.<!UNRESOLVED_REFERENCE!>otherBuilder<!>()
    val other: BothWithArguments.<!UNRESOLVED_REFERENCE!>OtherBuilder<!>? = null
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, localProperty, nullableType,
primaryConstructor, propertyDeclaration, starProjection, stringLiteral */
