/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.generators

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.java.JavaVisibilities
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.copy
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.extensions.FirStatusTransformerExtension
import org.jetbrains.kotlin.fir.java.declarations.FirJavaClass
import org.jetbrains.kotlin.fir.java.declarations.FirJavaConstructor
import org.jetbrains.kotlin.fir.java.declarations.FirJavaField
import org.jetbrains.kotlin.fir.java.declarations.FirJavaMethod
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.config.AccessLevel
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations
import org.jetbrains.kotlin.lombok.config.LombokService
import org.jetbrains.kotlin.lombok.config.lombokService

class LombokDeclarationStatusTransformer(session: FirSession) : FirStatusTransformerExtension(session) {
    private val requiredArgsConstructorPart = RequiredArgsConstructorGeneratorPart(session)

    override fun needTransformStatus(declaration: FirDeclaration): Boolean {
        return declaration is FirJavaField ||
                declaration is FirJavaMethod ||
                declaration is FirJavaClass ||
                declaration is FirJavaConstructor ||
                declaration is FirConstructor && declaration.isPrimary
    }

    override fun transformFieldStatus(
        status: FirCallableDeclarationStatus,
        field: FirField,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirCallableDeclarationStatus {
        if (containingClass == null) return status
        val lombokService = session.lombokService

        if (lombokService.getUtilityClass(containingClass) != null) {
            return if (status.isStatic) status else status.copy(isStatic = true)
        }

        val fieldDefaults = lombokService.getFieldDefaults(containingClass)
        val visibility = when {
            status.visibility != JavaVisibilities.PackageVisibility -> null
            status.isStatic -> null
            field.symbol.getCompilerRequiredAnnotationByClassId(LombokNames.PACKAGE_PRIVATE_ID) != null -> null
            fieldDefaults != null && fieldDefaults.level != AccessLevel.NONE -> fieldDefaults.level.toVisibility(field.symbol)
            session.lombokService.config.fieldDefaultPrivate -> Visibilities.Private
            session.lombokService.getValue(containingClass) == null -> null
            else -> Visibilities.Private
        } ?: return status
        return status.copy(visibility = visibility)
    }

    override fun transformFunctionStatus(
        status: FirCallableDeclarationStatus,
        function: FirNamedFunction,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean
    ): FirCallableDeclarationStatus {
        if (containingClass == null ||
            status.isStatic ||
            session.lombokService.getUtilityClass(containingClass) == null
        ) return status

        return status.copy(isStatic = true)
    }

    override fun transformClassStatus(
        status: FirClassLikeDeclarationStatus,
        regularClass: FirRegularClass,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirClassLikeDeclarationStatus {
        val isValue = session.lombokService.getValue(regularClass.symbol) != null
        val isUtilityClass = session.lombokService.getUtilityClass(regularClass.symbol) != null
        // Lombok makes static only the types declared directly in a utility class: an inner class of such a type stays inner
        val isInUtilityClass = containingClass != null && session.lombokService.getUtilityClass(containingClass) != null

        return status.copy(
            modality = if (isValue || isUtilityClass) Modality.FINAL else status.modality,
            isInner = status.isInner && !isUtilityClass && !isInUtilityClass
        )
    }

    override fun transformConstructorStatus(
        status: FirCallableDeclarationStatus,
        constructor: FirConstructor,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirCallableDeclarationStatus {
        if (containingClass !is FirClassSymbol || status.visibility == Visibilities.Private) return status

        val visibility = if (constructor is FirJavaConstructor) {
            when {
                // Only hide synthetic constructors (default no-args from Java analysis), not user-declared ones:
                // Lombok never hides explicit constructors.
                constructor.source?.kind !is KtFakeSourceElementKind.ImplicitConstructor -> null
                session.lombokService.getUtilityClass(containingClass) != null -> Visibilities.Private
                containingClass.hasConstructorHiddenByStaticFactory(constructor) -> Visibilities.Private
                constructor.valueParameters.isEmpty() -> {
                    containingClass.plainNoArgsConstructorVisibility()
                        ?: if (containingClass.hasDefaultConstructorHiddenByConstructorWithArgs()) Visibilities.Private else null
                }
                else -> null
            }
        } else if (constructor.isPrimary && requiredArgsConstructorPart.generatesStaticFactory(containingClass)) {
            // The static factory of a Kotlin class delegates to its primary constructor, which it then stands in for,
            // as the constructor generated for a Java class does. Only once it is actually generated, though, or the
            // class could not be constructed at all.
            Visibilities.Private
        } else {
            null
        }

        return visibility?.let { status.copy(visibility = it) } ?: status
    }

    private fun FirClassSymbol<*>.hasConstructorHiddenByStaticFactory(constructor: FirConstructor): Boolean {
        val constructors = session.lombokService.extractConstructorAnnotations(this)
        return constructors.any { it.hidesExplicitConstructor(session, this, constructor) }
    }

    private fun FirClassLikeSymbol<*>.hasDefaultConstructorHiddenByConstructorWithArgs(): Boolean {
        val lombokService = session.lombokService
        val classSymbol = fullyExpandedClass(session) ?: return false
        val constructors = lombokService.extractConstructorAnnotations(classSymbol)
        if (constructors.any {
                it.generatesPlainNoArgsConstructor(classSymbol) && it.accessLevel.toVisibility(classSymbol) != null
            }
        ) return false
        return constructors.any { it.accessLevel.toVisibility(this) != null } || lombokService.getSuperBuilder(classSymbol) != null
    }

    private fun FirClassLikeSymbol<*>.plainNoArgsConstructorVisibility(): Visibility? {
        val classSymbol = fullyExpandedClass(session) ?: return null
        return session.lombokService.extractConstructorAnnotations(classSymbol).firstNotNullOfOrNull {
            if (it.generatesPlainNoArgsConstructor(classSymbol)) it.accessLevel.toVisibility(classSymbol) else null
        }
    }

    private fun LombokService.extractConstructorAnnotations(classSymbol: FirClassSymbol<*>): List<ConeLombokAnnotations.ConstructorAnnotation> {
        return listOfNotNull(
            getNoArgsConstructor(classSymbol),
            getAllArgsConstructor(classSymbol),
            getRequiredArgsConstructor(classSymbol),
            getBuilder(classSymbol)?.asAllArgsConstructor(classSymbol),
            getValue(classSymbol)?.asAllArgsConstructor(classSymbol),
        ).takeIf { it.isNotEmpty() }
        // @Data is a special case, as it is generated only when we have no other constructors
            ?: listOfNotNull(getData(classSymbol)?.asRequiredArgsConstructor(classSymbol))
    }
}
