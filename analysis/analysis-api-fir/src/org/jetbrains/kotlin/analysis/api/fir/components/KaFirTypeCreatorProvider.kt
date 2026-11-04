/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.components

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.types.typeCreation.KaFirTypeCreator
import org.jetbrains.kotlin.analysis.api.fir.utils.coneType
import org.jetbrains.kotlin.analysis.api.internals.KaInternalsTypeCreatorProvider
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.analysis.api.types.typeCreation.KaClassTypeBuilder
import org.jetbrains.kotlin.analysis.api.types.typeCreation.KaFunctionTypeBuilder
import org.jetbrains.kotlin.analysis.api.types.typeCreation.KaTypeCreator
import org.jetbrains.kotlin.analysis.api.types.typeCreation.KaTypeParameterTypeBuilder
import org.jetbrains.kotlin.fir.types.ConeClassLikeType

internal class KaFirTypeCreatorProvider(
    override val analysisSessionProvider: () -> KaFirSession
) : KaFirSessionComponent(), KaInternalsTypeCreatorProvider {
    val backingTypeCreator by lazy { KaFirTypeCreator(analysisSession) }

    override val typeCreator: KaTypeCreator
        get() = entryPointImplementation {
            backingTypeCreator
        }

    @KaExperimentalApi
    override fun <T : KaClassType> copy(type: T, init: KaClassTypeBuilder.() -> Unit): KaClassType = entryPointImplementation {
        val sourceSymbol = type.symbol
        val sourceIsMarkedNullable = type.isMarkedNullable
        val sourceAnnotationClassIds = type.annotations.classIds.toList()
        val sourceQualifiers = type.qualifiers
        val ownTypeArguments = sourceQualifiers.last().typeArguments
        val outerQualifiers = sourceQualifiers.dropLast(1)

        // A type of a local class also has arguments for the type parameters that the class captures from its containing declarations.
        // The qualifiers do not show them, and `KaClassTypeBuilder` cannot provide them, so they are taken from the source cone type,
        // where they follow the arguments shown in the qualifiers, and passed to the type creator separately.
        // For example, for `fun <T> box(t: T) = object { val v = t }`, the type of `box("s")` has no arguments in its only qualifier,
        // but its cone type has `String` as the captured argument for `T`. Without it, `v` would not have the type `String` in the copy.
        val sourceCapturedTypeArguments = (type.coneType as? ConeClassLikeType)?.typeArguments.orEmpty()
            .drop(sourceQualifiers.sumOf { it.typeArguments.size })

        backingTypeCreator.classType(sourceSymbol, sourceCapturedTypeArguments) {
            isMarkedNullable = sourceIsMarkedNullable
            typeArguments { ownTypeArguments }
            outerClasses { index, _ ->
                typeArguments { outerQualifiers.getOrNull(index)?.typeArguments.orEmpty() }
            }
            annotations(sourceAnnotationClassIds)
            init()
        } as KaClassType
    }

    @KaExperimentalApi
    override fun copy(type: KaUsualClassType, init: KaClassTypeBuilder.() -> Unit): KaUsualClassType = entryPointImplementation {
        copy(type as KaClassType, init) as KaUsualClassType
    }

    @KaExperimentalApi
    override fun copy(type: KaFunctionType, init: KaFunctionTypeBuilder.() -> Unit): KaType = entryPointImplementation {
        val sourceIsMarkedNullable = type.isMarkedNullable
        val sourceIsSuspend = type.isSuspend
        val sourceIsReflectType = type.isReflectType
        val sourceContextParameterTypes = type.contextParameterTypes
        val sourceReceiverType = type.receiverType
        val sourceParameters = type.parameters
        val sourceReturnType = type.returnType
        val sourceAnnotationClassIds = type.annotations.classIds.toList()

        typeCreator.functionType {
            isMarkedNullable = sourceIsMarkedNullable
            isSuspend = sourceIsSuspend
            isReflectType = sourceIsReflectType
            for (contextParameterType in sourceContextParameterTypes) {
                contextParameter(contextParameterType)
            }
            receiverType = sourceReceiverType
            for (parameter in sourceParameters) {
                valueParameter(parameter.name, parameter.type)
            }
            returnType = sourceReturnType
            annotations(sourceAnnotationClassIds)
            init()
        }
    }

    @KaExperimentalApi
    override fun copy(
        type: KaTypeParameterType,
        init: KaTypeParameterTypeBuilder.() -> Unit,
    ): KaTypeParameterType = entryPointImplementation {
        val sourceSymbol = type.symbol
        val sourceIsMarkedNullable = type.isMarkedNullable
        val sourceAnnotationClassIds = type.annotations.classIds.toList()

        typeCreator.typeParameterType(sourceSymbol) {
            isMarkedNullable = sourceIsMarkedNullable
            annotations(sourceAnnotationClassIds)
            init()
        }
    }
}
