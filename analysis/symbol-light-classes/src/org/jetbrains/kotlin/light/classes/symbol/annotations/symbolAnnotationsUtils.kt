/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.light.classes.symbol.annotations

import com.intellij.psi.*
import com.intellij.psi.impl.light.LightReferenceListBuilder
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotation
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue
import org.jetbrains.kotlin.analysis.api.components.asPsiType
import org.jetbrains.kotlin.analysis.api.javaInterop.isPrimitiveBacked
import org.jetbrains.kotlin.analysis.api.session.useSiteModule
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaAnnotatedSymbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.asJava.classes.annotateByTypeAnnotationProvider
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.light.classes.symbol.classes.SymbolLightClassBase
import org.jetbrains.kotlin.light.classes.symbol.utils.NullabilityAnnotation
import org.jetbrains.kotlin.light.classes.symbol.utils.asAnnotationQualifier
import org.jetbrains.kotlin.light.classes.symbol.utils.getContainingSymbolsWithSelf
import org.jetbrains.kotlin.light.classes.symbol.utils.getRequiredNullabilityAnnotation
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.JvmStandardClassIds.JVM_OVERLOADS_CLASS_ID
import org.jetbrains.kotlin.name.JvmStandardClassIds.JVM_SYNTHETIC_ANNOTATION_CLASS_ID
import org.jetbrains.kotlin.name.StandardClassIds

internal fun KaAnnotatedSymbol.hasJvmSyntheticAnnotation(): Boolean {
    if (this is KaPropertySymbol) return backingFieldSymbol?.hasJvmSyntheticAnnotation() == true
    return JVM_SYNTHETIC_ANNOTATION_CLASS_ID in annotations
}

internal fun KaAnnotatedSymbol.getJvmNameFromAnnotation(): String? {
    return stringArgumentFromAnnotation(JvmStandardClassIds.Annotations.JvmName)
}

internal fun KaAnnotatedSymbol.getJvmExposeBoxedNameFromAnnotation(): String? {
    return stringArgumentFromAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_CLASS_ID)
}

internal fun KaAnnotatedSymbol.getIntroducedAtVersionFromAnnotation(): String? {
    return stringArgumentFromAnnotation(StandardClassIds.Annotations.IntroducedAt)
}

private fun KaAnnotatedSymbol.stringArgumentFromAnnotation(annotationClassId: ClassId): String? {
    val annotation = findAnnotation(annotationClassId)
    return annotation?.let {
        (it.arguments.firstOrNull()?.expression as? KaAnnotationValue.ConstantValue)?.value?.value as? String
    }
}

context(session: KaSession)
internal fun isHiddenByDeprecation(symbol: KaAnnotatedSymbol): Boolean {
    val deprecation = symbol.deprecation
    return deprecation?.level == KaDeprecationLevel.HIDDEN &&
            // see KT-80649
            !symbol.annotations.contains(JvmStandardClassIds.Annotations.Java.Deprecated)
}

context(_: KaSession)
internal fun isHiddenOrSynthetic(symbol: KaAnnotatedSymbol): Boolean {
    return isHiddenByDeprecation(symbol) || symbol.hasJvmSyntheticAnnotation()
}

internal fun KaAnnotatedSymbol.hasJvmFieldAnnotation(): Boolean = JvmStandardClassIds.Annotations.JvmField in annotations

/**
 * Returns whether this symbol has `@kotlin.Deprecated` or `@java.lang.Deprecated`, either of which makes the declaration deprecated for
 * Java.
 */
internal fun KaAnnotatedSymbol.hasDeprecatedAnnotation(): Boolean = annotations.let {
    StandardClassIds.Annotations.Deprecated in it || JvmStandardClassIds.Annotations.Java.Deprecated in it
}

internal fun KaAnnotatedSymbol.hasIntroducedAtAnnotation(): Boolean = StandardClassIds.Annotations.IntroducedAt in annotations

internal fun KaAnnotatedSymbol.hasJvmOverloadsAnnotation(): Boolean = JVM_OVERLOADS_CLASS_ID in annotations

internal fun KaAnnotatedSymbol.hasJvmNameAnnotation(): Boolean = JvmStandardClassIds.Annotations.JvmName in annotations

/** @see org.jetbrains.kotlin.light.classes.symbol.methods.jvmExposeBoxedMode */
internal fun KaAnnotatedSymbol.hasJvmExposeBoxedAnnotation(): Boolean {
    return JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_CLASS_ID in annotations
}

internal fun KaAnnotatedSymbol.hasJvmStaticAnnotation(): Boolean = JvmStandardClassIds.Annotations.JvmStatic in annotations

internal fun KaAnnotatedSymbol.hasInlineOnlyAnnotation(): Boolean = StandardClassIds.Annotations.InlineOnly in annotations

context(_: KaSession)
internal fun suppressWildcardMode(
    symbol: KaDeclarationSymbol,
    declarationFilter: (KaDeclarationSymbol) -> Boolean = { true },
): Boolean? = getContainingSymbolsWithSelf(symbol).firstNotNullOfOrNull { symbol ->
    symbol.takeIf(declarationFilter)?.suppressWildcard()
}

internal fun KaAnnotatedSymbol.suppressWildcard(): Boolean? {
    if (hasJvmWildcardAnnotation()) return true
    return getJvmSuppressWildcardsFromAnnotation()
}

internal fun KaAnnotatedSymbol.getJvmSuppressWildcardsFromAnnotation(): Boolean? {
    val annotation = findAnnotation(JvmStandardClassIds.Annotations.JvmSuppressWildcards) ?: return null

    val argument = annotation.arguments.firstOrNull()
    return (argument?.expression as? KaAnnotationValue.ConstantValue)?.value?.value as? Boolean != false
}

internal fun KaAnnotatedSymbol.hasJvmWildcardAnnotation(): Boolean = JvmStandardClassIds.Annotations.JvmWildcard in annotations

internal fun KaAnnotatedSymbol.findAnnotation(classId: ClassId): KaAnnotation? = annotations[classId].firstOrNull()

context(session: KaSession)
internal fun computeThrowsList(
    symbol: KaAnnotatedSymbol,
    builder: LightReferenceListBuilder,
    useSitePosition: PsiElement,
    containingClass: SymbolLightClassBase,
) {
    if (containingClass.isEnum && symbol is KaNamedFunctionSymbol && symbol.name == StandardNames.ENUM_VALUE_OF && symbol.isStatic) {
        builder.addReference(IllegalArgumentException::class.qualifiedName)
        builder.addReference(NullPointerException::class.qualifiedName)
    }

    val annoApp = symbol.findAnnotation(JvmStandardClassIds.Annotations.Throws) ?: return

    fun handleAnnotationValue(annotationValue: KaAnnotationValue) {
        when (annotationValue) {
            is KaAnnotationValue.ArrayValue -> {
                annotationValue.values.forEach(::handleAnnotationValue)
            }

            is KaAnnotationValue.ClassLiteralValue -> {
                if (annotationValue.type is KaClassType) {
                    val psiType = annotationValue.type.asPsiType(
                        useSitePosition,
                        allowErrorTypes = true,
                        KaTypeMappingMode.DEFAULT,
                        containingClass.isAnnotationType,
                        allowNonJvmPlatforms = true,
                    )
                    (psiType as? PsiClassType)?.let {
                        builder.addReference(it)
                    }
                }
            }

            else -> {}
        }
    }

    annoApp.arguments.forEach { handleAnnotationValue(it.expression) }
}

@KaImplementationDetail
context(session: KaSession)
fun annotateByKtType(
    psiType: PsiType,
    ktType: KaType,
    annotationParent: PsiElement,
    inferNullabilityForTypeArguments: Boolean,
): PsiType {
    fun getAnnotationsSequence(type: KaType): Sequence<List<PsiAnnotation>> = sequence {
        val unwrappedType = when (type) {
            // We assume that flexible types have to have the same set of annotations on upper and lower bound.
            // Also, the upper bound is more similar to the resulting PsiType as it has fewer restrictions.
            is KaFlexibleType -> type.upperBound
            else -> type
        }

        val explicitTypeAnnotations = unwrappedType.annotations.mapNotNull { annotationApplication ->
            val classId = annotationApplication.classId ?: return@mapNotNull null
            SymbolLightSimpleAnnotation(
                classId.asFqNameString(),
                annotationParent,
                annotationApplication.arguments.map { it.toLightClassAnnotationArgument(useSiteModule) },
                annotationApplication.psi,
            )
        }

        // Original type should be used to infer nullability
        val typeNullability = when {
            !inferNullabilityForTypeArguments && type is KaTypeParameterType -> NullabilityAnnotation.NOT_REQUIRED
            psiType !is PsiPrimitiveType && type.isPrimitiveBacked -> NullabilityAnnotation.NON_NULLABLE
            else -> getRequiredNullabilityAnnotation(type)
        }

        val nullabilityAnnotation = typeNullability.asAnnotationQualifier?.let {
            SymbolLightSimpleAnnotation(it, annotationParent)
        }

        yield(explicitTypeAnnotations + listOfNotNull(nullabilityAnnotation))

        if (unwrappedType is KaClassType) {
            unwrappedType.typeArguments.forEach { typeProjection ->
                typeProjection.type?.let {
                    yieldAll(getAnnotationsSequence(it))
                }
            }
        }
    }

    return psiType.annotateByTypeAnnotationProvider(getAnnotationsSequence(ktType))
}
