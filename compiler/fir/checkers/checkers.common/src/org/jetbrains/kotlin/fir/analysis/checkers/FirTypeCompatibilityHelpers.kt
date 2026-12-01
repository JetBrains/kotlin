/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.collectUpperBounds
import org.jetbrains.kotlin.fir.declarations.isFullValueClass
import org.jetbrains.kotlin.fir.declarations.isInlineClass
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.isPlatformValueClass
import org.jetbrains.kotlin.fir.isPrimitiveType
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.scopes.platformClassMapper
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.withNullability
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.kotlin.utils.addToStdlib.ifTrue

class TypeInfo(
    val type: ConeKotlinType,
    val directType: ConeKotlinType,
    val canHaveSubtypesAccordingToK1: Boolean,
) {
    override fun toString(): String = "$type"
}

context(holder: SessionHolder)
val TypeInfo.isEnumClass: Boolean get() = checkStructurally { it.toClassSymbol(holder.session)?.isEnumClass == true }

context(holder: SessionHolder)
val TypeInfo.isPrimitive: Boolean get() = checkStructurally { it.isPrimitiveOrNullablePrimitive }

context(holder: SessionHolder)
val TypeInfo.isBuiltin: Boolean get() = checkStructurally { it.toClassSymbol(holder.session)?.isBuiltin == true }

context(holder: SessionHolder)
val TypeInfo.isFullValueClassOrObject: Boolean
    get() = checkStructurally {
        val symbol = it.toClassSymbol(holder.session)
        symbol is FirRegularClassSymbol &&
                (symbol.isFullValueClass || symbol.isPlatformValueClass(holder.session) || symbol.isMappedToPlatformValueClass(holder.session))
    }

context(holder: SessionHolder)
val TypeInfo.isInlineValueClass: Boolean get() = checkStructurally { it.toRegularClassSymbol(holder.session)?.isInlineClass == true }

context(holder: SessionHolder)
val TypeInfo.isAnnotationClass: Boolean get() = checkStructurally { it.toClassSymbol(holder.session)?.isAnnotationClass == true }

context(holder: SessionHolder)
val TypeInfo.isDataClassOrObject: Boolean get() = checkStructurally { it.toClassSymbol(holder.session)?.isData == true }

context(holder: SessionHolder)
val TypeInfo.isFinal: Boolean
    get() = type.normalizesToNothing() || checkStructurally { it.toClassSymbol(holder.session)?.isFinalClass == true }

context(holder: SessionHolder)
val TypeInfo.isClass: Boolean
    get() = type.normalizesToNothing() || checkStructurally { it.toClassSymbol(holder.session)?.isClass == true }

private val FirClassSymbol<*>.isBuiltin get() = isPrimitiveType() || classId == StandardClassIds.String || isEnumClass

context(holder: SessionHolder)
internal val TypeInfo.isNullableEnum get() = isEnumClass && type.isMarkedOrFlexiblyNullable

context(holder: SessionHolder)
val TypeInfo.isValueClass: Boolean
    get() = isInlineValueClass || isFullValueClassOrObject

context(holder: SessionHolder)
val TypeInfo.isStructuralClass: Boolean
    get() = isValueClass || isDataClassOrObject || isEnumClass || isAnnotationClass

context(holder: SessionHolder)
internal fun TypeInfo.isIdentityLess(session: FirSession): Boolean =
    session.identityLessPlatformDeterminer.isIdentityLess(this) || isValueClass

context(holder: SessionHolder)
internal val TypeInfo.isNotNullPrimitive get() = isPrimitive && !type.isMarkedOrFlexiblyNullable

private val FirClassSymbol<*>.isFinalClass get() = isClass && isFinal

// NB: This is what RULES1 means then it says "class".
private val FirClassSymbol<*>.isClass get() = !isInterface

internal fun ConeKotlinType.isEnum(session: FirSession): Boolean = toRegularClassSymbol(session)?.isEnumClass == true

internal fun ConeKotlinType.isClass(session: FirSession): Boolean = toRegularClassSymbol(session) != null

fun ConeKotlinType.toTypeInfo(session: FirSession): TypeInfo {
    val bounds = collectUpperBounds(session.typeContext).map { it.replaceArgumentsWithStarProjections() }
    val type = bounds.ifNotEmpty { ConeTypeIntersector.intersectTypes(session.typeContext, this) }?.fullyExpandedType(session)
        ?: StandardTypes.NullableAny

    return TypeInfo(
        type, directType = this,
        // In K1's intersector, `canHaveSubtypes()` is called for `nullabilityStripped`.
        withNullability(nullable = false, session.typeContext).canHaveSubtypesAccordingToK1(session),
    )
}

internal fun ConeKotlinType.toKotlinTypeIfPlatform(session: FirSession): ConeClassLikeType? =
    session.platformClassMapper.getCorrespondingKotlinClass(classId)?.constructClassLikeType(typeArguments, isMarkedNullable, attributes)

internal fun ConeKotlinType.toPlatformTypeIfKotlin(session: FirSession): ConeClassLikeType? =
    session.platformClassMapper.getCorrespondingPlatformClass(classId)?.constructClassLikeType(typeArguments, isMarkedNullable, attributes)

class ArgumentInfo(
    val argument: FirExpression,
    val userType: ConeKotlinType,
    val originalType: ConeKotlinType,
    val session: FirSession,
) {
    val smartCastType: ConeKotlinType by lazy { userType.fullyExpandedType(session) }

    val originalTypeInfo: TypeInfo get() = originalType.toTypeInfo(session)

    val smartCastTypeInfo: TypeInfo get() = smartCastType.toTypeInfo(session)

    override fun toString(): String = "${argument.source?.text} :: $userType"
}

private val FirExpression.mostOriginalTypeIfSmartCast: ConeKotlinType
    get() = when (this) {
        is FirSmartCastExpression -> originalExpression.mostOriginalTypeIfSmartCast
        else -> resolvedType
    }

context(context: CheckerContext)
internal fun FirExpression.toArgumentInfo(): ArgumentInfo {
    // Don't report any warnings based on unstable smart casts.
    val expressionWithStableType = when (this) {
        is FirSmartCastExpression -> this.takeIf { isStable } ?: originalExpression
        else -> this
    }

    return ArgumentInfo(
        expressionWithStableType,
        userType = expressionWithStableType.resolvedType.finalApproximationOrSelf(),
        originalType = expressionWithStableType.mostOriginalTypeIfSmartCast.fullyExpandedType().finalApproximationOrSelf(),
        context.session,
    )
}

context(context: CheckerContext)
internal fun shouldReportAsPerRules1(l: TypeInfo, r: TypeInfo): Boolean {
    if (l.type.isNothingOrNullableNothing || r.type.isNothingOrNullableNothing) return false
    val combined = ConeTypeIntersector.intersectTypes(context.session.typeContext, listOf(l.type, r.type))
    return combined.normalizesToNothing()
}

private fun ConeKotlinType.getCounterpartRelativelyToPlatform(session: FirSession): ConeKotlinType? =
    toKotlinTypeIfPlatform(session) ?: toPlatformTypeIfKotlin(session)

context(sessionHolder: SessionHolder)
private fun ConeKotlinType.isSubtypeOf(other: ConeKotlinType): Boolean {
    val isDirectSubtype = isSubtypeOf(other, sessionHolder.session)
    val counterpart = other.getCounterpartRelativelyToPlatform(sessionHolder.session)
    return isDirectSubtype || counterpart?.let { isSubtypeOf(it, sessionHolder.session) } == true
}

context(sessionHolder: SessionHolder)
internal fun areUnrelated(a: ConeKotlinType, b: ConeKotlinType): Boolean {
    return !a.isSubtypeOf(b) && !b.isSubtypeOf(a)
}

context(sessionHolder: SessionHolder)
private fun ConeKotlinType.makeNotNull(): ConeKotlinType = withNullability(nullable = false, sessionHolder.session.typeContext)

context(context: CheckerContext)
internal fun areRelated(a: TypeInfo, b: TypeInfo): Boolean = !areUnrelated(a.type.makeNotNull(), b.type.makeNotNull())

@Suppress("SuspiciousWhenOverConeKotlinType")
context(sessionHolder: SessionHolder)
fun ConeKotlinType.normalizeByRules1(): ConeKotlinType {
    fun intersectByRules1(a: ConeKotlinType, b: ConeKotlinType): ConeKotlinType {
        // `A & B == A.fmap { it & B } == A.fmap { B & it } == A.fmap { B.fmap { b -> b & it } }`
        val simplifiedA = a.fmap { aType ->
            b.checkStructurally { bType -> shouldReportAsPerRules1(aType, bType) }.ifTrue { StandardTypes.Nothing } ?: aType
        }
        val simplifiedB = b.fmap { bType ->
            a.checkStructurally { aType -> shouldReportAsPerRules1(aType, bType) }.ifTrue { StandardTypes.Nothing } ?: bType
        }
        return ConeTypeIntersector.intersectTypes(sessionHolder.session.typeContext, listOf(simplifiedA, simplifiedB))
    }

    return when (this) {
        is ConeIntersectionType -> intersectedTypes.map { it.normalizeByRules1() }
            .reduce { acc, type -> intersectByRules1(acc, type) }
        is ConeUnionType -> ConeTypeUnifier.unify(
            primaryType = primaryType.normalizeByRules1(),
            richErrorTypes = richErrorTypes.map { it.normalizeByRules1() },
            attributes, sessionHolder.session.typeContext,
        )
        else -> this
    }
}

/**
 * See [KT-57779](https://youtrack.jetbrains.com/issue/KT-57779) for more information.
 */
context(sessionHolder: SessionHolder)
private fun shouldReportAsPerRules1(a: ConeKotlinType, b: ConeKotlinType): Boolean {
    val oneIsFinal = a.toRegularClassSymbol()?.isFinal == true || b.toRegularClassSymbol()?.isFinal == true
    val bothAreConcrete = a is ConeClassLikeType && b is ConeClassLikeType
    val bothAreClasses = a.toClassSymbol()?.isClass == true && b.toClassSymbol()?.isClass == true

    return when {
        oneIsFinal -> areUnrelated(a, b)
        bothAreConcrete && bothAreClasses -> areUnrelated(a, b)
        else -> false
    }
}

context(_: SessionHolder)
private fun TypeInfo.checkStructurally(check: (ConeKotlinType) -> Boolean): Boolean = type.checkStructurally(check)

/**
 * Generalizes a property of a single [ConeClassLikeType] to intersections and unions.
 *
 * Consider, for instance:
 *
 * ```
 * class A
 * class B
 * enum class C { ... }
 * ```
 *
 * 1. `A | C isEnum == false`
 * 1. `(A | C) & (C | B) isEnum == true`
 */
context(sessionHolder: SessionHolder)
private inline fun ConeKotlinType.checkStructurally(crossinline check: (ConeKotlinType) -> Boolean): Boolean =
    // Ensure Nothing appeared precisely because of the replacement, and it hadn't been there before.
    !normalizesToNothing() && fmap { if (check(it)) StandardTypes.Nothing else it }.normalizesToNothing()

context(_: SessionHolder)
private fun ConeKotlinType.normalizesToNothing(): Boolean = normalizeByRules1().isNothingOrNullableNothing

/**
 * Deeply replaces the components of a structural type.
 *
 * The existing [ConeTypeIntersector] and [ConeTypeUnifier] only normalize basic edge cases
 * of intersections and unions, such as some components being [Nothing].
 * Instead of complicating their logic, you can use [fmap] to bring "smarter normalization on demand".
 *
 * > `A & C == Nothing <=> A.fmap { it & C } == Nothing`:
 * > 1. `(A | B).fmap { it & C } == (A & C | B & C) == (A | B) & C`
 * > 1. `(A & B).fmap { it & C } == ((A & C) & (B & C)) == (A & B) & C`
 */
@Suppress("SuspiciousWhenOverConeKotlinType")
context(sessionHolder: SessionHolder)
private fun ConeKotlinType.fmap(transform: (ConeKotlinType) -> ConeKotlinType): ConeKotlinType = when (this) {
    is ConeIntersectionType -> ConeTypeIntersector.intersectTypes(
        context = sessionHolder.session.typeContext,
        types = intersectedTypes.map { it.fmap(transform) },
    )
    is ConeUnionType -> ConeTypeUnifier.unify(
        // If a specific error union component is absent, no `check` against its
        // "slot" with `Nothing` is run - why should the primary be different?
        primaryType = primaryType.takeIf { !it.isNothing }?.let(transform) ?: primaryType,
        richErrorTypes = richErrorTypes.map(transform),
        attributes, sessionHolder.session.typeContext,
    )
    else -> transform(this)
}

context(context: CheckerContext)
internal fun shouldReportWeakEqualityBoundWarning(
    l: TypeInfo, r: TypeInfo,
    lBound: TypeInfo, rBound: TypeInfo,
): Boolean {
    return !l.type.makeNotNull().isSubtypeOf(rBound.type.makeNotNull()) && !r.type.makeNotNull().isSubtypeOf(lBound.type.makeNotNull())
}
