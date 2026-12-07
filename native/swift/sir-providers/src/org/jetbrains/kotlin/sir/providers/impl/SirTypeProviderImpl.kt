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
import org.jetbrains.kotlin.sir.providers.impl.BridgeProvider.SirCustomTypeTranslatorImpl
import org.jetbrains.kotlin.sir.providers.source.KotlinRuntimeElement
import org.jetbrains.kotlin.sir.providers.source.KotlinSource
import org.jetbrains.kotlin.sir.providers.source.KotlinType
import org.jetbrains.kotlin.sir.providers.utils.KotlinCoroutineSupportModule
import org.jetbrains.kotlin.sir.providers.utils.KotlinRuntimeModule
import org.jetbrains.kotlin.sir.providers.utils.KotlinRuntimeSupportModule
import org.jetbrains.kotlin.sir.util.SirCinteropModule
import org.jetbrains.kotlin.sir.util.SirSwiftModule
import org.jetbrains.kotlin.sir.util.expandedType
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstance
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.addToStdlib.ifTrue

public class SirTypeProviderImpl(
    private val sirSession: SirSession,
    override val errorTypeStrategy: ErrorTypeStrategy,
    override val unsupportedTypeStrategy: ErrorTypeStrategy,
    private val collectionsV2: Boolean = false,
) : SirTypeProvider {

    @ConsistentCopyVisibility
    public data class TypeTranslationCtx internal constructor(
        val currentPosition: SirTypeVariance,
        val reportErrorType: (String) -> Nothing,
        val reportUnsupportedType: () -> Nothing,
        val processTypeImports: (List<SirImport>) -> Unit,
        val requiresHashableAsAny: Boolean,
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
    ): SirType = translateType(
        TypeTranslationCtx(
            currentPosition = position,
            reportErrorType = reportErrorType,
            reportUnsupportedType = reportUnsupportedType,
            processTypeImports = processTypeImports,
            requiresHashableAsAny = requiresHashableAsAny,
        )
    )

    private fun KaType.translateType(
        ctx: TypeTranslationCtx,
    ): SirType =
        buildSirType(this@translateType, ctx)
            .handleErrors(ctx.reportErrorType, ctx.reportUnsupportedType)
            .handleImports(ctx.processTypeImports)

    private val KaUsualClassType.isCollectionV2Type: Boolean
        get() = collectionsV2 && classId in listOf(StandardClassIds.List, StandardClassIds.MutableList)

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

                            // Flow<E> becomes a typed `KotlinTypedFlow<E>`; Flow<*> falls through to the erased `any KotlinFlow`.
                            if (kaType.classId in FLOW_CLASS_IDS) {
                                val protocol = kaType.symbol.toSir().primaryDeclaration as SirProtocol
                                val elementArg = kaType.typeArguments.singleOrNull()
                                if (elementArg is KaTypeArgumentWithVariance) {
                                    val elementType = elementArg.type
                                    val translatedElement = when {
                                        elementType.isErasedFlowElement() ->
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
                                    // Like collections, never fall back to the erased `any KotlinFlow`:
                                    // the visibility checker relies on a typed flow keeping its element, see [keepsTypeArgumentsInSwift].
                                    // ```kotlin
                                    // fun take(flow: Flow<Set<SomeInterface>>)  // Swift: unavailable stub, not `flow: any KotlinFlow`
                                    // ```
                                    return@withSessions SirUnsupportedType
                                }
                            }

                            // TODO: Use custom generated typed collection types KT-88831
                            if (kaType.isCollectionV2Type) {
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
                                        return@withSessions SirType.Origin.ReifiedType.List(
                                            typedProtocol = when (kaType.classId) {
                                                StandardClassIds.List -> KotlinRuntimeSupportModule.typedList
                                                StandardClassIds.MutableList -> KotlinRuntimeSupportModule.typedMutableList
                                                else -> KotlinRuntimeSupportModule.typedList
                                            },
                                            typedStruct = when (kaType.classId) {
                                                StandardClassIds.List -> KotlinRuntimeSupportModule.typedListImpl
                                                StandardClassIds.MutableList -> KotlinRuntimeSupportModule.typedMutableListImpl
                                                else -> KotlinRuntimeSupportModule.typedListImpl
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
                                is SirAvailability.Available, is SirAvailability.Hidden ->
                                    if (classSymbol is KaClassSymbol && classSymbol.classKind == KaClassKind.INTERFACE) {
                                        SirExistentialType(classSymbol.toSir().allDeclarations.firstIsInstance<SirProtocol>())
                                    } else {
                                        nominalTypeFromClassSymbol(classSymbol)
                                    }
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
        return@withSessions when (symbol.upperBounds.size) {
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
            is SirType.Metatype -> {
                type.handleImports(processTypeImports)
            }
            is SirErrorType -> {}
            SirUnsupportedType -> {}
        }
        return this
    }

    private fun nominalTypeFromClassSymbol(
        symbol: KaClassLikeSymbol,
    ): SirNominalType? = sirSession.withSessions {
        symbol.toSir().allDeclarations.firstIsInstanceOrNull<SirScopeDefiningDeclaration>()?.let(::SirNominalType)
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

        private val FLOW_CLASS_IDS = listOf(
            FLOW_CLASS_ID,
            SHARED_FLOW_CLASS_ID, MUTABLE_SHARED_FLOW_CLASS_ID,
            STATE_FLOW_CLASS_ID, MUTABLE_STATE_FLOW_CLASS_ID,
        )

        private val COLLECTION_CLASS_IDS = setOf(StandardClassIds.Set, StandardClassIds.Map, StandardClassIds.List)

        /**
         * Checks whether [type] is translated to a Swift generic type that keeps the type arguments of [type]:
         * ```kotlin
         * List<String>          // Swift: [String]
         * Flow<String>          // Swift: any KotlinTypedFlow<String>
         * ClosedRange<Int>      // Swift: ClosedRange<Int32>
         * ```
         * If the type arguments can't be translated, these types become unsupported instead of erased.
         *
         * Swift erases the type arguments of any other generic type, so Kotlin can't prove them for a value coming from Swift:
         * ```kotlin
         * Box<String>           // Swift: Box
         * MutableList<String>   // Swift: any MutableList
         * ClosedRange<String>   // Swift: any ClosedRange
         * Flow<Unit>            // Swift: any KotlinTypedFlow<any _KotlinBridgeable>
         * ```
         */
        context(ka: KaSession)
        fun keepsTypeArgumentsInSwift(type: KaClassType): Boolean = when (type.classId) {
            in COLLECTION_CLASS_IDS -> true
            in FLOW_CLASS_IDS -> type.typeArguments.singleOrNull()?.type?.isErasedFlowElement() == false
            else -> SirCustomTypeTranslatorImpl.bridgedRangeElementType(type) != null
        }

        /**
         * `Flow<Unit>` is exported with an erased element type (KT-85163):
         * ```kotlin
         * fun take(flow: Flow<Unit>)  // Swift: flow: any KotlinTypedFlow<any _KotlinBridgeable>
         * ```
         */
        context(ka: KaSession)
        private fun KaType.isErasedFlowElement(): Boolean = classId == KaStandardTypeClassIds.UNIT
    }
}
