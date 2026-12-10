/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.annotations

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotation
import org.jetbrains.kotlin.analysis.api.annotations.KaNamedAnnotationValue
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.evaluate.FirAnnotationValueConverter
import org.jetbrains.kotlin.analysis.api.fir.toKaAnnotation
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.fir.FirAnnotationContainer
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.symbols.resolvedAnnotationsWithClassIds
import org.jetbrains.kotlin.fir.symbols.resolvedCompilerRequiredAnnotations
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.utils.exceptions.checkWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withClassEntry
import java.lang.annotation.ElementType

internal fun mapAnnotationParameters(annotation: FirAnnotation): Map<Name, FirExpression> {
    if (annotation is FirAnnotationCall && annotation.arguments.isEmpty()) return emptyMap()

    checkWithAttachment(annotation.resolved, { "By now the annotations argument mapping should have been resolved" }) {
        withFirEntry("annotation", annotation)
        withClassEntry("annotationTypeRef", annotation.annotationTypeRef)
        @OptIn(UnresolvedExpressionTypeAccess::class)
        withClassEntry("coneTypeOrNull", annotation.coneTypeOrNull)
        @OptIn(UnsafeExpressionUtility::class)
        annotation.toReferenceUnsafe()?.let { withClassEntry("calleeReference", it) }
    }

    return annotation.argumentMapping.mapping.mapKeys { [name, _] -> name }
}

context(analysisSession: KaFirSession)
internal fun annotationsByClassId(
    firSymbol: FirBasedSymbol<*>,
    classId: ClassId,
    annotationContainer: FirAnnotationContainer = firSymbol.fir,
): List<KaAnnotation> {
    val session = analysisSession.firSession
    if (firSymbol.isFromCompilerRequiredAnnotationsPhase(classId, session)) {
        // This is safe to iterate over the collection without indices since all annotations after 582b640b commit
        // declared as `MutableOrEmptyList<FirAnnotation>`, so:
        // - `replaceAnnotations` replaces the entire collection without modifications
        // - `transformAnnotations` theoretically may modify annotations, but it is not allowed due
        // to the compiler contract to change already published annotations – only their content can be changed
        return annotationContainer.resolvedCompilerRequiredAnnotations(firSymbol).mapNotNull { annotation ->
            if (annotation.toAnnotationNonErrorClassId(session) != classId) {
                return@mapNotNull null
            }

            annotation.toKaAnnotation()
        }
    }

    return annotationContainer.resolvedAnnotationsWithClassIds(firSymbol).mapNotNull { annotation ->
        if (annotation.toAnnotationNonErrorClassId(session) != classId) {
            return@mapNotNull null
        }

        annotation.toKaAnnotation()
    }
}

context(analysisSession: KaFirSession)
internal fun computeAnnotationArguments(annotation: FirAnnotation): List<KaNamedAnnotationValue> {
    if (annotation is FirAnnotationCall) {
        if (annotation.arguments.isEmpty()) return emptyList()

        val symbol = annotation.containingDeclarationSymbol
        if (symbol.fir.resolvePhase < FirResolvePhase.ANNOTATION_ARGUMENTS) {
            when (annotation.toAnnotationClassId(analysisSession.firSession)) {
                StandardClassIds.Annotations.Target -> return computeKotlinTargetAnnotationArguments(annotation)
                JvmStandardClassIds.Annotations.Java.Target -> return computeJavaTargetAnnotationArguments(annotation)
            }
        }

        symbol.lazyResolveToPhase(FirResolvePhase.ANNOTATION_ARGUMENTS)
    }

    return FirAnnotationValueConverter.toNamedConstantValue(mapAnnotationParameters(annotation))
}

context(analysisSession: KaFirSession)
private fun computeTargetAnnotationArguments(
    annotation: FirAnnotation,
    expectedEnumClassId: ClassId,
    annotationParameterName: Name,
    nameMapper: (String) -> String?,
): List<KaNamedAnnotationValue> {
    val rawValues = annotation.findFromArgumentMapping(expectedEnumClass = expectedEnumClassId, nameMapper)

    // The mapping has no enum entries for red code such as `x = []` too, so check the written arguments
    if (rawValues.isEmpty() && !annotation.passesOnlyEmptyArrayLiterals(annotationParameterName)) {
        return emptyList()
    }

    val token = analysisSession.token
    val value = KaFirNamedAnnotationValue(
        annotationParameterName,
        KaArrayAnnotationValueImpl(
            values = rawValues.map {
                KaEnumEntryAnnotationValueImpl(
                    callableId = CallableId(classId = expectedEnumClassId, callableName = Name.identifier(it)),
                    sourcePsi = null,
                    token
                )
            },
            sourcePsi = null,
            token
        ),
    )

    return listOf(value)
}

context(analysisSession: KaFirSession)
private fun computeKotlinTargetAnnotationArguments(annotation: FirAnnotation): List<KaNamedAnnotationValue> {
    val enumClassId = StandardClassIds.AnnotationTarget
    val parameterName = StandardClassIds.Annotations.ParameterNames.targetAllowedTargets
    return computeTargetAnnotationArguments(annotation, enumClassId, parameterName) { KotlinTarget.valueOrNull(it)?.name }
}

context(analysisSession: KaFirSession)
private fun computeJavaTargetAnnotationArguments(annotation: FirAnnotation): List<KaNamedAnnotationValue> {
    val enumClassId = JvmStandardClassIds.Annotations.Java.ElementType
    val parameterName = StandardClassIds.Annotations.ParameterNames.value
    return computeTargetAnnotationArguments(annotation, enumClassId, parameterName) {
        ElementType.entries.firstOrNull { enumValue -> enumValue.name == it }?.name
    }
}

private fun <T> FirAnnotation.findFromArgumentMapping(expectedEnumClass: ClassId, transformer: (String) -> T?): Set<T> = buildSet {
    fun addIfMatching(arg: FirExpression) {
        if (arg !is FirQualifiedAccessExpression) return
        val callableSymbol = arg.calleeReference.toResolvedCallableSymbol() ?: return
        if (callableSymbol.containingClassLookupTag()?.classId != expectedEnumClass) return
        val identifier = callableSymbol.name.identifier
        transformer(identifier)?.let(::add)
    }

    for (arg in argumentMapping.mapping.values) {
        arg.unwrapAndFlattenArgument(flattenArrays = true).forEach(::addIfMatching)
    }
}

/**
 * Returns whether the annotation call has arguments, each passing an empty array literal to [parameterName], as in
 * `@Target(allowedTargets = [])` or `@Target(*[])`.
 */
private fun FirAnnotation.passesOnlyEmptyArrayLiterals(parameterName: Name): Boolean =
    this is FirAnnotationCall && arguments.isNotEmpty() && arguments.all { argument ->
        val value = when (argument) {
            is FirNamedArgumentExpression -> argument.expression.takeIf { argument.name == parameterName }
            is FirSpreadArgumentExpression -> argument.expression
            else -> null
        }

        value is FirCollectionLiteral && value.arguments.isEmpty()
    }

context(analysisSession: KaFirSession)
internal fun annotations(
    firSymbol: FirBasedSymbol<*>,
    annotationContainer: FirAnnotationContainer = firSymbol.fir,
): List<KaAnnotation> = annotationContainer.resolvedAnnotationsWithClassIds(firSymbol).map { annotation ->
    annotation.toKaAnnotation()
}

internal fun annotationClassIds(
    firSymbol: FirBasedSymbol<*>,
    useSiteSession: FirSession,
    annotationContainer: FirAnnotationContainer = firSymbol.fir,
): Collection<ClassId> = annotationContainer.resolvedAnnotationsWithClassIds(firSymbol).mapNotNull {
    it.toAnnotationNonErrorClassId(useSiteSession)
}

internal fun hasAnnotation(
    firSymbol: FirBasedSymbol<*>,
    classId: ClassId,
    useSiteSession: FirSession,
    annotationContainer: FirAnnotationContainer = firSymbol.fir,
): Boolean = if (firSymbol.isFromCompilerRequiredAnnotationsPhase(classId, useSiteSession)) {
    // This is safe to iterate over the collection without indices since all annotations after 582b640b commit
    // declared as `MutableOrEmptyList<FirAnnotation>`, so:
    // - `replaceAnnotations` replaces the entire collection without modifications
    // - `transformAnnotations` theoretically may modify annotations, but it is not allowed due
    // to the compiler contract to change already published annotations – only their content can be changed
    annotationContainer.resolvedCompilerRequiredAnnotations(firSymbol).any {
        it.toAnnotationNonErrorClassId(useSiteSession) == classId
    }
} else {
    annotationContainer.resolvedAnnotationsWithClassIds(firSymbol).any {
        it.toAnnotationNonErrorClassId(useSiteSession) == classId
    }
}

private fun FirBasedSymbol<*>.isFromCompilerRequiredAnnotationsPhase(classId: ClassId, session: FirSession): Boolean {
    val requiredAnnotations = session.annotationPlatformSupport.requiredAnnotations
    return fir.resolvePhase < FirResolvePhase.TYPES && classId in requiredAnnotations
}
