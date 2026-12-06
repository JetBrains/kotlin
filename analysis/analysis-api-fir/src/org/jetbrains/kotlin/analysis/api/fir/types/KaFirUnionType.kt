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
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeUnionType
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.fir.types.isNothingOrNullableNothing
import org.jetbrains.kotlin.fir.types.renderForDebugging
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.fir.types.withNullability

@OptIn(KaExperimentalApi::class)
internal class KaFirUnionType(
    override val coneType: ConeUnionType,
    override val analysisSession: KaFirSession,
) : KaUnionType(), KaFirType {

    override val primaryType: KaType
        get() = entryPointImplementation {
            val primaryType = coneType.primaryType
            val nonErrorPrimaryType = when {
                !primaryType.isErrorComponent() -> primaryType
                primaryType.isMarkedNullable -> StandardTypes.NullableNothing
                else -> StandardTypes.Nothing
            }
            firSymbolBuilder.typeBuilder.buildKtType(nonErrorPrimaryType)
        }

    override val errorTypes: List<KaType>
        get() = entryPointImplementation {
            val primaryType = coneType.primaryType
            val errorTypes = if (primaryType.isErrorComponent()) {
                [primaryType.withNullability(false, analysisSession.firSession.typeContext)] + coneType.richErrorTypes
            } else {
                coneType.richErrorTypes
            }
            errorTypes.map { errorType -> firSymbolBuilder.typeBuilder.buildKtType(errorType) }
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

    // For `x: C | E1` and `fun C.f(): E2`, FIR infers `E2 | E1` for `x|.f()` with `E2` as the primary type,
    // while `E2 | E1` written in code has a `Nothing` primary type
    private fun ConeKotlinType.isErrorComponent(): Boolean {
        val session = analysisSession.firSession
        if (isNothingOrNullableNothing) return false
        return fullyExpandedType(session).withNullability(false, session.typeContext).isBoundedByRichError(session)
    }
}
