/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.generators

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.copy
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.extensions.FirStatusTransformerExtension
import org.jetbrains.kotlin.fir.java.declarations.FirJavaClass
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.lombok.config.lombokService

class LombokUtilityClassStatusTransformer(session: FirSession) : FirStatusTransformerExtension(session) {
    override fun needTransformStatus(declaration: FirDeclaration): Boolean {
        return declaration is FirField ||
                declaration is FirProperty ||
                declaration is FirRegularClass ||
                declaration is FirConstructor ||
                declaration is FirNamedFunction
    }

    private fun transformStatus(
        status: FirCallableDeclarationStatus,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirCallableDeclarationStatus {
        if (
            isLocal ||
            containingClass !is FirClassSymbol ||
            status.isStatic ||
            session.lombokService.getUtilityClass(containingClass) == null
        ) return status

        return status.copy(isStatic = true)
    }

    override fun transformFieldStatus(
        status: FirCallableDeclarationStatus,
        field: FirField,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirCallableDeclarationStatus {
        return transformStatus(status, containingClass, isLocal)
    }

    override fun transformPropertyStatus(
        status: FirCallableDeclarationStatus,
        property: FirProperty,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean
    ): FirCallableDeclarationStatus {
        return transformStatus(status, containingClass, isLocal)
    }

    override fun transformFunctionStatus(
        status: FirCallableDeclarationStatus,
        function: FirNamedFunction,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean
    ): FirCallableDeclarationStatus {
        return transformStatus(status, containingClass, isLocal)
    }

    override fun transformClassStatus(
        status: FirClassLikeDeclarationStatus,
        regularClass: FirRegularClass,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirClassLikeDeclarationStatus {
        val isUtilityClass = session.lombokService.getUtilityClass(regularClass.symbol) != null
        val modality = if (isUtilityClass) Modality.FINAL else status.modality

        if (regularClass !is FirJavaClass)
            return status.copy(modality = modality)

        val isInUtilityClass = !isLocal && containingClass is FirClassSymbol &&
                session.lombokService.getUtilityClass(containingClass) != null

        return status.copy(
            modality = modality,
            isInner = status.isInner && !isUtilityClass && !isInUtilityClass
        )
    }

    override fun transformConstructorStatus(
        status: FirCallableDeclarationStatus,
        constructor: FirConstructor,
        containingClass: FirClassLikeSymbol<*>?,
        isLocal: Boolean,
    ): FirCallableDeclarationStatus {
        if (
            containingClass !is FirClassSymbol ||
            status.visibility == Visibilities.Private ||
            constructor.source?.kind !is KtFakeSourceElementKind.ImplicitConstructor ||
            session.lombokService.getUtilityClass(containingClass) == null
        ) return status

        return status.copy(visibility = Visibilities.Private)
    }
}
