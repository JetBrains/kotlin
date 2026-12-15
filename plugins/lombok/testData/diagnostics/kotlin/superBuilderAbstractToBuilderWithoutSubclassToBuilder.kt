// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// An abstract entity has no builder implementation of its own to return from `toBuilder()`: only its
// subclasses can provide one, so each of them needs `toBuilder = true` too, as in Lombok.
@SuperBuilder(toBuilder = true)
abstract class AbstractBase(val a: String)

@SuperBuilder
<!ABSTRACT_CLASS_MEMBER_NOT_IMPLEMENTED!>class WithoutToBuilder<!>(a: String, val b: Int) : AbstractBase(a)

@SuperBuilder(toBuilder = true)
class WithToBuilder(a: String, val b: Int) : AbstractBase(a)

@SuperBuilder(toBuilder = true)
sealed class SealedBase(val a: String)

@SuperBuilder
<!ABSTRACT_CLASS_MEMBER_NOT_IMPLEMENTED!>class SealedWithoutToBuilder<!>(a: String) : SealedBase(a)

// An abstract subclass doesn't have to implement it.
@SuperBuilder
abstract class AbstractWithoutToBuilder(a: String) : AbstractBase(a)

fun test(base: AbstractBase) {
    base.toBuilder().a("copy").build()
    WithToBuilder.builder().a("a").b(1).build().toBuilder().b(2).build()
}

/* GENERATED_FIR_TAGS: capturedType, classDeclaration, functionDeclaration, integerLiteral, primaryConstructor,
propertyDeclaration, sealed, starProjection, stringLiteral */
