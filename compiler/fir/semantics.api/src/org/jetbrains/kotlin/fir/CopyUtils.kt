/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.fir.declarations.FirTypeAlias
import org.jetbrains.kotlin.fir.declarations.getStringArgument
import org.jetbrains.kotlin.fir.declarations.utils.expandedClassLikeType
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.FirImplicitInvokeCallBuilder
import org.jetbrains.kotlin.fir.expressions.builder.buildImplicitInvokeCall
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.extensions.typeAttributeExtensions
import org.jetbrains.kotlin.fir.resolve.directExpansionType
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

inline fun FirFunctionCall.copyAsImplicitInvokeCall(
    setupCopy: FirImplicitInvokeCallBuilder.() -> Unit
): FirImplicitInvokeCall {
    val original = this

    return buildImplicitInvokeCall {
        source = original.source
        annotations.addAll(original.annotations)
        typeArguments.addAll(original.typeArguments)
        explicitReceiver = original.explicitReceiver
        dispatchReceiver = original.dispatchReceiver
        extensionReceiver = original.extensionReceiver
        argumentList = original.argumentList
        calleeReference = original.calleeReference

        setupCopy()
    }
}

fun FirTypeRef.resolvedTypeFromPrototype(
    type: ConeKotlinType,
    fallbackSource: KtSourceElement?,
): FirResolvedTypeRef {
    if (this is FirResolvedTypeRef) {
        return withReplacedSourceAndType(source ?: fallbackSource, type)
    }
    return type.toFirResolvedTypeRef(source ?: fallbackSource, this as? FirUserTypeRef)
}

/**
 * [shouldExpandTypeAliases] should be set to `false` if this function is called during deserialization of some binary declaration
 * For details see KT-57876
 *
 * [expansionForTypeAlias] expands a type alias of an annotation class while its declaration may not be resolved yet, see
 * [expandedAnnotationClassId].
 */
fun List<FirAnnotation>.computeTypeAttributes(
    session: FirSession,
    predefined: List<ConeAttribute<*>> = emptyList(),
    allowExtensionFunctionType: Boolean = true,
    shouldExpandTypeAliases: Boolean,
    expansionForTypeAlias: ((FirTypeAlias) -> ConeSimpleKotlinType?)? = null,
): ConeAttributes {
    if (this.isEmpty()) {
        if (predefined.isEmpty()) return ConeAttributes.Empty
        return ConeAttributes.create(predefined)
    }
    val attributes = mutableListOf<ConeAttribute<*>>()
    var parameterName: ParameterNameTypeAttribute? = null
    attributes += predefined
    val customAnnotations = mutableListOf<FirAnnotation>()
    for (annotation in this) {
        val classId = when {
            !shouldExpandTypeAliases -> annotation.resolvedType.classId
            expansionForTypeAlias != null -> annotation.expandedAnnotationClassId(session, expansionForTypeAlias)
            else -> annotation.tryExpandClassId(session)
        }
        when (classId) {
            CompilerConeAttributes.Exact.ANNOTATION_CLASS_ID -> attributes += CompilerConeAttributes.Exact
            CompilerConeAttributes.NoInfer.ANNOTATION_CLASS_ID -> attributes += CompilerConeAttributes.NoInfer
            CompilerConeAttributes.ExtensionFunctionType.ANNOTATION_CLASS_ID -> when {
                allowExtensionFunctionType -> attributes += CompilerConeAttributes.ExtensionFunctionType
            }
            CompilerConeAttributes.ContextFunctionTypeParams.ANNOTATION_CLASS_ID ->
                attributes +=
                    CompilerConeAttributes.ContextFunctionTypeParams(
                        annotation.extractContextParameterCount() ?: 0
                    )
            ParameterNameTypeAttribute.ANNOTATION_CLASS_ID -> {
                // ConeAttributes.create() will always take the last attribute of a given type,
                // where ParameterName should prefer the first annotation.
                if (parameterName == null) {
                    // The name is only available at this stage when reading for metadata but can help cut down on memory use if known.
                    val knownName = annotation.getStringArgument(StandardNames.NAME)?.let { Name.identifier(it) }
                    parameterName = ParameterNameTypeAttribute(name = knownName, listOf(annotation))
                } else {
                    // Preserve all ParameterName annotations to check for repeated errors.
                    parameterName = ParameterNameTypeAttribute(parameterName.name, parameterName.annotations + annotation)
                }
            }
            CompilerConeAttributes.UnsafeVariance.ANNOTATION_CLASS_ID -> attributes += CompilerConeAttributes.UnsafeVariance
            CompilerConeAttributes.EnhancedNullability.ANNOTATION_CLASS_ID -> attributes += CompilerConeAttributes.EnhancedNullability
            else -> {
                val attributeFromPlugin = session.extensionService.typeAttributeExtensions.firstNotNullOfOrNull {
                    it.extractAttributeFromAnnotation(annotation)
                }
                if (attributeFromPlugin != null) {
                    attributes += attributeFromPlugin
                } else {
                    customAnnotations += annotation
                }
            }
        }
    }

    if (parameterName != null) {
        attributes += parameterName
    }
    if (customAnnotations.isNotEmpty()) {
        attributes += CustomAnnotationTypeAttribute(customAnnotations)
    }

    return ConeAttributes.create(attributes)
}

/**
 * Returns the class ID of [this] annotation, with its type aliases expanded by [expansionForTypeAlias].
 *
 * Unlike [fullyExpandedType], it doesn't cache the expansion in the type, as [expansionForTypeAlias] may not know an expansion yet.
 */
fun FirAnnotation.expandedAnnotationClassId(
    session: FirSession,
    expansionForTypeAlias: (FirTypeAlias) -> ConeSimpleKotlinType?,
): ClassId? {
    var type: ConeClassLikeType = unexpandedConeClassLikeType ?: return null
    var expandedTypeAliases: MutableSet<ClassId>? = null
    while (true) {
        val expansion = type.directExpansionType(session) { expansionForTypeAlias(it) ?: it.expandedClassLikeType } as? ConeClassLikeType
            ?: return type.classId
        // Mutually recursive type aliases
        if (expandedTypeAliases == null) expandedTypeAliases = hashSetOf()
        if (!expandedTypeAliases.add(type.lookupTag.classId)) return type.classId
        type = expansion
    }
}

private fun FirAnnotation.tryExpandClassId(session: FirSession): ClassId? {
    return when (val directlyExpanded = unexpandedConeClassLikeType?.directExpansionType(session) { it.expandedClassLikeType }) {
        null -> unexpandedConeClassLikeType?.classId // mutually recursive typealiases
        else -> directlyExpanded.fullyExpandedType(session).classId
    }
}

private fun FirAnnotation.extractContextParameterCount(): Int? =
    (argumentMapping.mapping[StandardNames.CONTEXT_FUNCTION_TYPE_PARAMETER_COUNT_NAME] as? FirLiteralExpression)?.value as? Int
