/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.builder.buildFunctionTypeParameter
import org.jetbrains.kotlin.fir.expressions.FirAnnotationCall
import org.jetbrains.kotlin.fir.expressions.FirErrorAnnotationCall
import org.jetbrains.kotlin.fir.expressions.FirStatement
import org.jetbrains.kotlin.fir.resolve.TypeResolutionConfiguration
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.*
import org.jetbrains.kotlin.fir.types.impl.FirQualifierPartImpl
import org.jetbrains.kotlin.fir.types.impl.FirTypeArgumentListImpl
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.fir.visitors.transformSingle
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

/** Recursively replaces all resolved type refs with their delegated type refs */
internal object FirUnresolveTypeRefsTransformer : FirTransformer<Nothing?>() {
    override fun <E : FirElement> transformElement(element: E, data: Nothing?): E {
        @Suppress("UNCHECKED_CAST")
        return element.transformChildren(this, data) as E
    }

    override fun transformResolvedTypeRef(resolvedTypeRef: FirResolvedTypeRef, data: Nothing?): FirTypeRef {
        return resolvedTypeRef.delegatedTypeRef?.transformSingle(this, data) ?: resolvedTypeRef
    }
}

/**
 * Re-resolves each resolved type ref that has a delegated type ref from a copy of the delegated type ref, so a concurrent reader
 * sees either the old or the new resolved type ref in its slot, never an unresolved one.
 */
internal class FirReResolveTypeRefsTransformer(
    private val resolver: FirSpecificTypeResolverTransformer,
) : FirTransformer<TypeResolutionConfiguration>() {
    override fun <E : FirElement> transformElement(element: E, data: TypeResolutionConfiguration): E {
        @Suppress("UNCHECKED_CAST")
        return element.transformChildren(this, data) as E
    }

    override fun transformResolvedTypeRef(resolvedTypeRef: FirResolvedTypeRef, data: TypeResolutionConfiguration): FirTypeRef {
        val delegatedTypeRef = resolvedTypeRef.delegatedTypeRef ?: return resolvedTypeRef
        // The nested type refs, and the ones in the annotations that the copy shares, are re-resolved in place first,
        // so the copy keeps them and only its own node is resolved again
        delegatedTypeRef.transformChildren(this, data)
        val copy = (delegatedTypeRef as? FirUnresolvedTypeRef)?.copyNode() ?: delegatedTypeRef.copyWithUnresolvedTypeRefs()
        return resolver.transformTypeRef(copy, data)
    }

    /**
     * Leaves the arguments and the callee of an annotation call to ANNOTATION_ARGUMENTS, as [FirSpecificTypeResolverTransformer] does.
     */
    // A resolved type ref keeps the annotations of its type, so an annotation call can be reached again from its own type ref
    private val visitedAnnotationCalls = hashSetOf<FirAnnotationCall>()

    override fun transformAnnotationCall(annotationCall: FirAnnotationCall, data: TypeResolutionConfiguration): FirStatement {
        if (!visitedAnnotationCalls.add(annotationCall)) return annotationCall
        annotationCall.transformAnnotationTypeRef(this, data)
        annotationCall.transformTypeArguments(this, data)
        return annotationCall
    }

    override fun transformErrorAnnotationCall(
        errorAnnotationCall: FirErrorAnnotationCall,
        data: TypeResolutionConfiguration,
    ): FirStatement = transformAnnotationCall(errorAnnotationCall, data)
}

/**
 * Returns a copy of [this] type ref in which all resolved type refs are replaced with copies of their delegated type refs.
 * Unlike [FirUnresolveTypeRefsTransformer], it doesn't modify [this] type ref. The annotations are shared with [this] type ref.
 */
internal fun FirTypeRef.copyWithUnresolvedTypeRefs(): FirTypeRef = when (this) {
    is FirResolvedTypeRef -> delegatedTypeRef?.copyWithUnresolvedTypeRefs() ?: this
    is FirUnresolvedTypeRef -> copyWithUnresolvedTypeRefs()
    is FirImplicitTypeRef -> this
    else -> errorWithAttachment("Unexpected type ref ${this::class.simpleName}") {
        withFirEntry("typeRef", this@copyWithUnresolvedTypeRefs)
    }
}

private fun FirUnresolvedTypeRef.copyWithUnresolvedTypeRefs(): FirUnresolvedTypeRef = copyNode { it.copyWithUnresolvedTypeRefs() }

/**
 * Returns a copy of [this] type ref node, whose nested type refs are [copyNested] of the original ones.
 */
private fun FirUnresolvedTypeRef.copyNode(
    copyNested: (FirTypeRef) -> FirTypeRef = { it },
): FirUnresolvedTypeRef = when (val original = this) {
    is FirUserTypeRef -> buildUserTypeRef {
        source = original.source
        isMarkedNullable = original.isMarkedNullable
        annotations += original.annotations
        original.qualifier.mapTo(qualifier) { part ->
            val typeArgumentList = FirTypeArgumentListImpl(part.typeArgumentList.source).apply {
                part.typeArgumentList.typeArguments.mapTo(typeArguments) { it.copyWith(copyNested) }
            }

            FirQualifierPartImpl(part.source, part.name, typeArgumentList)
        }
    }

    is FirUnionTypeRef -> buildUnionTypeRef {
        source = original.source
        isMarkedNullable = original.isMarkedNullable
        annotations += original.annotations
        original.types.mapTo(types) { copyNested(it) }
    }

    is FirFunctionTypeRef -> buildFunctionTypeRefCopy(original) {
        receiverTypeRef = original.receiverTypeRef?.let(copyNested)
        returnTypeRef = copyNested(original.returnTypeRef)
        parameters.clear()
        original.parameters.mapTo(parameters) { parameter ->
            buildFunctionTypeParameter {
                source = parameter.source
                name = parameter.name
                returnTypeRef = copyNested(parameter.returnTypeRef)
            }
        }
        contextParameterTypeRefs.clear()
        original.contextParameterTypeRefs.mapTo(contextParameterTypeRefs) { copyNested(it) }
    }

    is FirIntersectionTypeRef -> buildIntersectionTypeRef {
        source = original.source
        isMarkedNullable = original.isMarkedNullable
        annotations += original.annotations
        leftType = copyNested(original.leftType)
        rightType = copyNested(original.rightType)
    }

    // It has no nested type refs
    is FirDynamicTypeRef -> original
}

private fun FirTypeProjection.copyWith(copyNested: (FirTypeRef) -> FirTypeRef): FirTypeProjection = when (val original = this) {
    is FirTypeProjectionWithVariance -> buildTypeProjectionWithVariance {
        source = original.source
        typeRef = copyNested(original.typeRef)
        variance = original.variance
    }

    is FirStarProjection, is FirPlaceholderProjection -> original
}
