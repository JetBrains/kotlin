/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.types

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirAnnotationListForType
import org.jetbrains.kotlin.analysis.api.fir.components.firSymbolBuilder
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.types.qualifiers.UsualClassTypeQualifierBuilder
import org.jetbrains.kotlin.analysis.api.fir.utils.ConeTypeRecursionGuard
import org.jetbrains.kotlin.analysis.api.fir.utils.buildAbbreviatedType
import org.jetbrains.kotlin.analysis.api.fir.utils.createPointer
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.types.KaResolvedClassTypeQualifier
import org.jetbrains.kotlin.analysis.api.types.KaTypePointer
import org.jetbrains.kotlin.analysis.api.types.KaTypeProjection
import org.jetbrains.kotlin.analysis.api.types.KaUsualClassType
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.errorWithFirSpecificEntries
import org.jetbrains.kotlin.fir.types.ConeClassLikeTypeImpl
import org.jetbrains.kotlin.fir.types.functionTypeKind
import org.jetbrains.kotlin.fir.types.renderForDebugging
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance

internal class KaFirUsualClassType(
    override val coneType: ConeClassLikeTypeImpl,
    override val analysisSession: KaFirSession,
) : KaUsualClassType(), KaFirType {

    override val classId: ClassId get() = entryPointImplementation { coneType.lookupTag.classId }

    override val symbol: KaClassLikeSymbol
        get() = entryPointImplementation {
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbolByLookupTag(coneType.lookupTag)
                ?: errorWithFirSpecificEntries("Class was not found", coneType = coneType)
        }

    override val qualifiers: List<KaResolvedClassTypeQualifier>
        get() = entryPointImplementation {
            UsualClassTypeQualifierBuilder.buildQualifiers(coneType)
        }

    override val typeArguments: List<KaTypeProjection> get() = entryPointImplementation { qualifiers.last().typeArguments }

    override val annotations: KaAnnotationList
        get() = entryPointImplementation {
            KaFirAnnotationListForType.create(coneType)
        }

    override val abbreviation: KaUsualClassType?
        get() = entryPointImplementation {
            buildAbbreviatedType(coneType)
        }

    override fun equals(other: Any?) = typeEquals(other)
    override fun hashCode() = typeHashcode()
    override fun toString() = coneType.renderForDebugging()

    @KaExperimentalApi
    override fun createPointer(): KaTypePointer<KaUsualClassType> = entryPointImplementation {
        return KaFirUsualClassTypePointer(coneType, analysisSession)
    }
}

private class KaFirUsualClassTypePointer(
    coneType: ConeClassLikeTypeImpl,
    analysisSession: KaFirSession,
) : KaTypePointer<KaUsualClassType> {
    private val coneTypePointer = coneType.createPointer(ConeTypeRecursionGuard(), analysisSession = analysisSession)

    @KaImplementationDetail
    override fun restore(session: KaSession): KaUsualClassType? = session.withValidityAssertion {
        requireIsInstance<KaFirSession>(session)

        val coneType = coneTypePointer.restore(analysisSession = session, guard = ConeTypeRecursionGuard()) ?: return null

        // Type aliases are not expanded, as in `KaSymbolByFirBuilder.TypeBuilder.buildKtType`: an alias to a function type, such as the
        // abbreviation of an expanded function type, is a `KaUsualClassType`.
        if (coneType.functionTypeKind(session.firSession, expandTypeAliases = false) != null) {
            return null
        }

        return KaFirUsualClassType(coneType, session)
    }
}
