// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149
// FIR_DUMP

import lombok.experimental.SuperBuilder

@SuperBuilder(toBuilder = true)
abstract class AbstractBase(val a: String)

@SuperBuilder(toBuilder = true)
class Impl(a: String, val b: Int) : AbstractBase(a)

@SuperBuilder(toBuilder = true)
sealed class SealedBase(val a: String)

@SuperBuilder(toBuilder = true)
class SealedImpl(a: String) : SealedBase(a)

fun test(base: AbstractBase, sealed: SealedBase) {
    // `toBuilder()` is declared on the abstract class too and returns its abstract builder, which knows
    // nothing of the subclass fields; `build()` on it returns the abstract type.
    val baseBuilder: AbstractBase.AbstractBaseBuilder<*, *> = base.toBuilder()
    val rebuilt: AbstractBase = baseBuilder.a("x").build()
    base.toBuilder().<!UNRESOLVED_REFERENCE!>b<!>(1)
    val notImpl: Impl = base.toBuilder().<!INITIALIZER_TYPE_MISMATCH!>build<!>()

    val sealedBuilder: SealedBase.SealedBaseBuilder<*, *> = sealed.toBuilder()
    val rebuiltSealed: SealedBase = sealedBuilder.a("y").build()

    // There is no implementation of the abstract builder to instantiate.
    val noImpl: AbstractBase.<!UNRESOLVED_REFERENCE!>AbstractBaseBuilderImpl<!>? = null
    val noSealedImpl: SealedBase.<!UNRESOLVED_REFERENCE!>SealedBaseBuilderImpl<!>? = null
    Impl.builder().a("a").b(1).build().toBuilder().b(2).build()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, localProperty, nullableType,
primaryConstructor, propertyDeclaration, sealed, starProjection, stringLiteral */
