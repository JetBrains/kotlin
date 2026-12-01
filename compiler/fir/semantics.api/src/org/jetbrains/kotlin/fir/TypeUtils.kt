/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.types.ConeTypeParameterLookupTag
import org.jetbrains.kotlin.fir.types.*

/**
 * Collects the upper bounds as either [ConeClassLikeType] or [ConeUnionType]s.
 */
fun ConeKotlinType?.collectUpperBounds(typeContext: ConeTypeContext): Set<ConeKotlinType> {
    if (this == null) return emptySet()

    val upperBounds = mutableSetOf<ConeKotlinType>()
    val seen = mutableSetOf<ConeKotlinType>()
    fun collect(type: ConeKotlinType) {
        if (!seen.add(type)) return // Avoid infinite recursion.

        when (type) {
            is ConeErrorType -> return // Ignore error types
            is ConeLookupTagBasedType -> when (type) {
                is ConeClassLikeType -> upperBounds.add(type)
                is ConeTypeParameterType -> {
                    val symbol = type.lookupTag.typeParameterSymbol
                    symbol.resolvedBounds.forEach {
                        with(typeContext) {
                            collect(it.coneType.withNullability(it.coneType.isNullableType() || type.isMarkedNullable, typeContext))
                        }
                    }
                }
            }
            is ConeTypeVariableType -> {
                val symbol = (type.typeConstructor.originalTypeParameter as? ConeTypeParameterLookupTag)?.typeParameterSymbol ?: return
                symbol.resolvedBounds.forEach { collect(it.coneType) }
            }
            is ConeDefinitelyNotNullType -> collect(type.original)
            is ConeIntersectionType -> type.intersectedTypes.forEach(::collect)
            is ConeUnionType -> upperBounds += ConeTypeUnifier.unify(
                primaryType = type.primaryType.leastUpperBound(typeContext),
                richErrorTypes = type.richErrorTypes.map { it.leastUpperBound(typeContext) },
                attributes, typeContext,
            )
            is ConeFlexibleType -> collect(type.upperBound)
            is ConeCapturedType -> type.constructor.supertypes?.forEach(::collect)
            is ConeIntegerConstantOperatorType -> upperBounds.add(type.getApproximatedType())
            is ConeStubType, is ConeIntegerLiteralConstantType -> {
                error("$type should not reach here")
            }
        }
    }

    collect(this)
    return upperBounds
}

fun ConeKotlinType.leastUpperBound(typeContext: ConeTypeContext): ConeKotlinType {
    val upperBounds = collectUpperBounds(typeContext).takeIf { it.isNotEmpty() } ?: return StandardTypes.NullableAny
    return ConeTypeIntersector.intersectTypes(typeContext, upperBounds)
}

fun ConeKotlinType.leastUpperBound(session: FirSession): ConeKotlinType = leastUpperBound(session.typeContext)
