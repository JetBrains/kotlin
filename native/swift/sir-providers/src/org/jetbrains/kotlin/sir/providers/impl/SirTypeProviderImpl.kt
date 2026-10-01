/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.sir.providers.impl

import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.sir.*
import org.jetbrains.kotlin.sir.providers.*
import org.jetbrains.kotlin.sir.providers.SirTypeProvider.ErrorTypeStrategy
import org.jetbrains.kotlin.sir.providers.source.KotlinRuntimeElement
import org.jetbrains.kotlin.sir.providers.source.KotlinSource
import org.jetbrains.kotlin.sir.providers.source.KotlinType
import org.jetbrains.kotlin.sir.providers.source.KotlinTypeParameterOrigin
import org.jetbrains.kotlin.sir.providers.utils.KotlinCoroutineSupportModule
import org.jetbrains.kotlin.sir.providers.utils.KotlinRuntimeModule
import org.jetbrains.kotlin.sir.providers.utils.KotlinRuntimeSupportModule
import org.jetbrains.kotlin.sir.util.SirCinteropModule
import org.jetbrains.kotlin.sir.util.SirSwiftModule
import org.jetbrains.kotlin.sir.util.expandedType
import org.jetbrains.kotlin.utils.addToStdlib.ifTrue

public class SirTypeProviderImpl(
    private val sirSession: SirSession,
    override val errorTypeStrategy: ErrorTypeStrategy,
    override val unsupportedTypeStrategy: ErrorTypeStrategy,
) : SirTypeProvider {

    @ConsistentCopyVisibility
    public data class TypeTranslationCtx internal constructor(
        val currentPosition: SirTypeVariance,
        val reportErrorType: (String) -> Nothing,
        val reportUnsupportedType: () -> Nothing,
        val processTypeImports: (List<SirImport>) -> Unit,
        val requiresHashableAsAny: Boolean,
        val resolveToUpperBounds: Boolean,
    ) {
        public fun anyRepresentativeType(): SirType =
            if (requiresHashableAsAny) SirType.anyHashable else KotlinRuntimeSupportModule.kotlinBridgeableType
    }

    context(ka: KaSession)
    override fun KaType.translateType(
        position: SirTypeVariance,
        reportErrorType: (String) -> Nothing,
        reportUnsupportedType: () -> Nothing,
        processTypeImports: (List<SirImport>) -> Unit,
        requiresHashableAsAny: Boolean,
        resolveToUpperBounds: Boolean,
    ): SirType = translateType(
        TypeTranslationCtx(
            currentPosition = position,
            reportErrorType = reportErrorType,
            reportUnsupportedType = reportUnsupportedType,
            processTypeImports = processTypeImports,
            requiresHashableAsAny = requiresHashableAsAny,
            resolveToUpperBounds = resolveToUpperBounds,
        )
    )

    private fun KaType.translateType(
        ctx: TypeTranslationCtx,
    ): SirType =
        buildSirType(this@translateType, ctx)
            .handleErrors(ctx.reportErrorType, ctx.reportUnsupportedType)
            .handleImports(ctx.processTypeImports)

    @OptIn(KaNonPublicApi::class)
    private fun buildSirType(ktType: KaType, ctx: TypeTranslationCtx): SirType {
        fun buildRegularType(kaType: KaType): SirType = sirSession.withSessions {
            when (kaType) {
                is KaUsualClassType -> {
                    when {
                        kaType.classId == KaStandardTypeClassIds.NOTHING -> SirNominalType(SirSwiftModule.never)
                        kaType.classId == KaStandardTypeClassIds.ANY -> ctx.anyRepresentativeType()

                        else -> {
                            if (sirSession.isClassIdSupported(kaType.classId)) {
                                val bridgeWrapper = kaType.toSirTypeBridge(ctx)
                                if (bridgeWrapper != null) return@withSessions bridgeWrapper.bridge.swiftType.optionalIfNeeded(kaType)
                                if (kaType.classId in COLLECTION_CLASS_IDS) return@withSessions SirUnsupportedType
                            }

                            // Intercept Flow<T> for typed generic wrapping in covariant position
                            if (kaType.classId in FLOW_CLASS_IDS) {
                                val protocol = kaType.symbol.toSir().primaryDeclaration as SirProtocol
                                val elementArg = kaType.typeArguments.singleOrNull()
                                if (elementArg is KaTypeArgumentWithVariance) {
                                    val elementType = elementArg.type
                                    val translatedElement = when {
                                        elementType.classId == KaStandardTypeClassIds.UNIT ->
                                            ctx.anyRepresentativeType().optionalIfNeeded(elementType)

                                        else -> elementType.translateType(ctx)
                                    }
                                    if (translatedElement !is SirErrorType && translatedElement !is SirUnsupportedType) {
                                        return@withSessions SirType.Origin.ReifiedType.Flow(
                                            typedProtocol = when (kaType.classId) {
                                                SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedSharedFlow
                                                MUTABLE_SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableSharedFlow
                                                STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedStateFlow
                                                MUTABLE_STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableStateFlow
                                                else -> KotlinCoroutineSupportModule.kotlinTypedFlow
                                            },
                                            typedStruct = when (kaType.classId) {
                                                SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedSharedFlowImpl
                                                MUTABLE_SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableSharedFlowImpl
                                                STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedStateFlowImpl
                                                MUTABLE_STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableStateFlowImpl
                                                else -> KotlinCoroutineSupportModule.kotlinTypedFlowImpl
                                            },
                                            elementType = translatedElement,
                                            erasedType = SirExistentialType(
                                                protocols = listOf(protocol to emptyList()),
                                                origin = KotlinType(kaType)
                                            ),
                                        ).reifiedType.optionalIfNeeded(kaType)
                                    }
                                }
                            }

                            val classSymbol = kaType.symbol
                            when (val availability = classSymbol.sirAvailability()) {
                                is SirAvailability.Available if availability.visibility < SirVisibility.PACKAGE -> null
                                is SirAvailability.Available, is SirAvailability.Hidden -> typeFromUsualClassType(kaType, ctx)
                                is SirAvailability.Unavailable -> null
                            }
                        }
                    }
                        ?.optionalIfNeeded(kaType)
                        ?: SirUnsupportedType
                }
                is KaFunctionType -> {
                    SirFunctionalType(
                        contextTypes = kaType.contextParameterTypes.map {
                            it.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip())).withEscapingIfNeeded()
                        },
                        parameterTypes = listOfNotNull(
                            kaType.receiverType?.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip()))
                                ?.withEscapingIfNeeded()
                        ) + kaType.parameterTypes
                            .map { it.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip())).withEscapingIfNeeded() },
                        isAsync = kaType.isSuspendFunctionType,
                        errorType = kaType.isSuspendFunctionType.ifTrue { SirType.any } ?: SirType.never,
                        returnType = kaType.returnType.translateType(ctx.copy(currentPosition = ctx.currentPosition)),
                    )
                        .withEscapingIfNeeded()
                        .optionalIfNeeded(kaType)
                }
                is KaTypeParameterType -> ctx.translateTypeParameterType(kaType)
                is KaErrorType
                    -> SirErrorType(kaType.errorMessage)
                else
                    -> SirErrorType("Unexpected type $kaType")
            }
        }

        return ktType.abbreviation?.let { buildRegularType(it) }
            ?: buildRegularType(ktType)
    }

    private fun TypeTranslationCtx.translateTypeParameterType(type: KaTypeParameterType): SirType = sirSession.withSessions {
        val symbol = type.symbol
        val fallbackType = SirUnsupportedType
        if (symbol.isReified) return@withSessions fallbackType
        val constraint = when (symbol.upperBounds.size) {
            0 -> anyRepresentativeType().optional()
            1 -> {
                val upperBound = symbol.upperBounds.single().translateType(this@translateTypeParameterType)
                if (type.isMarkedNullable) {
                    upperBound.optional()
                } else {
                    upperBound
                }
            }
            else -> fallbackType
        }
        if (resolveToUpperBounds) return@withSessions constraint
        val origin = KotlinTypeParameterOrigin(symbol)
        val typeParameter = SirTypeParameter(type.name.asString(), constraint.nonOptional(), origin)
        val type = SirTypeParameterType(typeParameter)
        if (constraint is SirOptionalType) type.optional() else type
    }

    private fun SirType.handleErrors(
        reportErrorType: (String) -> Nothing,
        reportUnsupportedType: () -> Nothing,
    ): SirType {
        if (this is SirErrorType && sirSession.errorTypeStrategy == ErrorTypeStrategy.Fail) {
            reportErrorType(reason)
        }
        if (this is SirUnsupportedType && sirSession.unsupportedTypeStrategy == ErrorTypeStrategy.Fail) {
            reportUnsupportedType()
        }
        return this
    }

    private fun SirType.handleImports(
        processTypeImports: (List<SirImport>) -> Unit,
    ): SirType {
        fun SirDeclaration.extractImport() {
            when (val origin = this.origin) {
                is KotlinSource -> {
                    val ktModule = sirSession.withSessions {
                        origin.symbol.containingModule
                    }
                    val sirModule = with(sirSession) {
                        ktModule.sirModule()
                    }
                    // We're being lazy here importing all spi's preventively
                    val spi = this@extractImport.attributes.filterIsInstance<SirAttribute.SPI>()

                    val imports = when (sirModule) {
                        is SirCinteropModule -> sirModule.importNames.map {
                            SirImport(it, spi = spi, conditionallyAvailable = true)
                        }
                        else ->
                            listOf(SirImport(sirModule.name, spi = spi))
                    }
                    processTypeImports(imports)
                }
                is KotlinRuntimeElement -> {
                    processTypeImports(listOf(SirImport(KotlinRuntimeModule.name)))
                }
                else -> {}
            }
        }

        val origin = origin
        if (origin is SirType.Origin.ReifiedType) {
            origin.erasedType.handleImports(processTypeImports)
        }
        when (this) {
            is SirNominalType -> {
                generateSequence(this) { it.parent }.forEach { type ->
                    type.typeArguments.forEach { it.handleImports(processTypeImports) }
                    type.typeDeclaration.extractImport()
                }
            }
            is SirExistentialType -> this.protocols.forEach { [protocol, typeArguments] ->
                protocol.extractImport()
                typeArguments.forEach { it.handleImports(processTypeImports) }
            }
            is SirFunctionalType -> {
                contextTypes.forEach { it.handleImports(processTypeImports) }
                parameterTypes.forEach { it.handleImports(processTypeImports) }
                errorType.handleImports(processTypeImports)
                returnType.handleImports(processTypeImports)
            }
            is SirTupleType -> {
                types.forEach { [_, type] -> type.handleImports(processTypeImports) }
            }
            is SirTypeParameterType -> {
                typeParameter.constraint?.handleImports(processTypeImports)
            }
            is SirType.Metatype -> {
                type.handleImports(processTypeImports)
            }
            is SirErrorType -> {}
            SirUnsupportedType -> {}
        }
        return this
    }

    private fun typeFromUsualClassType(
        kaType: KaUsualClassType,
        ctx: TypeTranslationCtx
    ): SirType? = sirSession.withSessions {
        val result = kaType.symbol.toSir()
        val primaryDeclaration = result.primaryDeclaration ?: return@withSessions null
        context(ctx) {
            reifiedListType(kaType, result) ?: erasedType(primaryDeclaration)
        }
    }

    context(session: KaSession, ctx: TypeTranslationCtx)
    private fun reifiedListType(
        kaType: KaType,
        result: SirTranslationResult,
    ): SirType? {
        if (!sirSession.collectionsV2) return null
        val [primaryDeclaration, typedListDeclarations] = when (result) {
            is SirTranslationResult.RegularClass -> result.primaryDeclaration to result.typedListDeclarations
            is SirTranslationResult.RegularInterface -> result.primaryDeclaration to result.typedListDeclarations
            else -> null to null
        }
        if (primaryDeclaration == null || typedListDeclarations == null) return null
        val typedProtocol = typedListDeclarations.first ?: return null
        val typedStruct = typedListDeclarations.third ?: return null

        val listClassIds = listOf(StandardClassIds.List, StandardClassIds.MutableList)
        val listType = sequence {
            yield(kaType)
            yieldAll(kaType.allSupertypes)
        }.filterIsInstance<KaClassType>().firstOrNull { it.classId in listClassIds } ?: return null
        val elementArg = listType.typeArguments.singleOrNull() as? KaTypeArgumentWithVariance ?: return null
        // TODO: Consider handling star projections KT-88831
        val elementType = elementArg.type.let {
            when {
                it is KaCapturedType -> return null
                it.classId == KaStandardTypeClassIds.UNIT -> ctx.anyRepresentativeType().optionalIfNeeded(it)
                else -> it.translateType(ctx)
            }
        }
        if (elementType is SirErrorType || elementType is SirUnsupportedType) return null

        val erasedType = erasedType(primaryDeclaration, KotlinType(kaType)) ?: return null
        return SirType.Origin.ReifiedType.List(
            typedProtocol = typedProtocol,
            typedStruct = typedStruct,
            elementType = elementType,
            erasedType = erasedType,
        ).reifiedType
    }

    private fun erasedType(
        primaryDeclaration: SirDeclaration,
        origin: SirType.Origin = SirType.Origin.Unknown,
    ): SirType? = when (primaryDeclaration) {
        is SirProtocol -> SirExistentialType(listOf(primaryDeclaration to emptyList()), origin)
        is SirScopeDefiningDeclaration -> SirNominalType(primaryDeclaration, origin = origin)
        else -> null
    }

    private fun SirType.optionalIfNeeded(originalKtType: KaType): SirType = sirSession.withSessions {
        if (originalKtType.isMarkedNullable && !originalKtType.isTypealiasToNullableType) {
            optional()
        } else {
            this@optionalIfNeeded
        }
    }

    context(ka: KaSession)
    private val KaType.isTypealiasToNullableType: Boolean
        get() = (symbol as? KaTypeAliasSymbol)?.expandedType?.isMarkedNullable ?: false

    private fun SirType.withEscapingIfNeeded(): SirType = when (this) {
        is SirFunctionalType -> copyAppendingAttributes(SirAttribute.Escaping)
        is SirNominalType -> if (isTypealiasOntoFunctionalType) {
            copyAppendingAttributes(SirAttribute.Escaping)
        } else {
            this
        }
        else -> this
    }

    private val SirNominalType.isTypealiasOntoFunctionalType: Boolean
        get() = (typeDeclaration as? SirTypealias)?.let { it.expandedType is SirFunctionalType } == true

    internal companion object {
        val FLOW_CLASS_ID = ClassId.fromString("kotlinx/coroutines/flow/Flow")
        val SHARED_FLOW_CLASS_ID = ClassId.fromString("kotlinx/coroutines/flow/SharedFlow")
        val MUTABLE_SHARED_FLOW_CLASS_ID = ClassId.fromString("kotlinx/coroutines/flow/MutableSharedFlow")
        val STATE_FLOW_CLASS_ID = ClassId.fromString("kotlinx/coroutines/flow/StateFlow")
        val MUTABLE_STATE_FLOW_CLASS_ID = ClassId.fromString("kotlinx/coroutines/flow/MutableStateFlow")

        val FLOW_CLASS_IDS = listOf(
            FLOW_CLASS_ID,
            SHARED_FLOW_CLASS_ID, MUTABLE_SHARED_FLOW_CLASS_ID,
            STATE_FLOW_CLASS_ID, MUTABLE_STATE_FLOW_CLASS_ID,
        )

        val COLLECTION_CLASS_IDS = setOf(StandardClassIds.Set, StandardClassIds.Map, StandardClassIds.List)
    }
}
