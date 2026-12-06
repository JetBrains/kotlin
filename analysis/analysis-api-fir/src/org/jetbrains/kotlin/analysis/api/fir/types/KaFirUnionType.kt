/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.types

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirAnnotationListForType
import org.jetbrains.kotlin.analysis.api.fir.components.firSymbolBuilder
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.utils.buildAbbreviatedType
import org.jetbrains.kotlin.analysis.api.fir.utils.createTypePointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaTypePointer
import org.jetbrains.kotlin.analysis.api.types.KaUnionType
import org.jetbrains.kotlin.analysis.api.types.KaUsualClassType
import org.jetbrains.kotlin.fir.types.ConeAttributes
import org.jetbrains.kotlin.fir.types.ConeUnionType
import org.jetbrains.kotlin.fir.types.errorComponents
import org.jetbrains.kotlin.fir.types.nonErrorComponent
import org.jetbrains.kotlin.fir.types.renderForDebugging
import org.jetbrains.kotlin.fir.types.withAttributes

@OptIn(KaExperimentalApi::class)
internal class KaFirUnionType(
    override val coneType: ConeUnionType,
    override val analysisSession: KaFirSession,
) : KaUnionType(), KaFirType {

    override val primaryType: KaType
        get() = entryPointImplementation {
            val firstComponent = coneType.components.first()
            val nonErrorComponent = coneType.nonErrorComponent(analysisSession.firSession)

            // For an error type as the first component, `nonErrorComponent()` returns `Nothing` with the annotations of that component.
            // They stay with the component in `errorTypes`
            val primaryType = nonErrorComponent.takeIf { it === firstComponent } ?: nonErrorComponent.withAttributes(ConeAttributes.Empty)
            firSymbolBuilder.typeBuilder.buildKtType(primaryType)
        }

    override val errorTypes: List<KaType>
        get() = entryPointImplementation {
            coneType.errorComponents(analysisSession.firSession).map { errorType -> firSymbolBuilder.typeBuilder.buildKtType(errorType) }
        }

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

    override fun createPointer(): KaTypePointer<KaUnionType> = entryPointImplementation {
        return createTypePointer(coneType, ::KaFirUnionType)
    }
}
