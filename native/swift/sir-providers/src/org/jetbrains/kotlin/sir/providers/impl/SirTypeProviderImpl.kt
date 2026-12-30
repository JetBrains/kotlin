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
import org.jetbrains.kotlin.sir.providers.utils.resolveUpperBound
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

    /**
     * Swift keeps the arguments of these types:
     * ```kotlin
     * List<String>          // Swift: [String]
     * Flow<String>          // Swift: any KotlinTypedFlow<String>
     * ClosedRange<Int>      // Swift: ClosedRange<Int32>
     * MyList<String>        // Swift, with collections V2 and `MyList<E> : List<E>`: a typed list with String elements
     * ```
     * Where a value comes from Swift, these types become unsupported rather than erased if their arguments can't be translated.
     * Ranges of other elements, like `ClosedRange<String>`, are always unsupported.
     *
     * Swift erases the arguments of all other type parameters:
     * ```kotlin
     * Box<String>           // Swift: Box
     * MutableList<String>   // Swift: any MutableList, without collections V2
     * List<Unit>            // Swift, with collections V2: any List_Typed<any _KotlinBridgeable>
     * Tagged<String, Int>   // with collections V2 and `Tagged<E, T> : List<E>`, only `E` is kept
     * ```
     *
     * `Flow<Unit>` is erased the same way, but is deliberately treated as keeping its element, so that it stays usable:
     * ```kotlin
     * fun observe(trigger: Flow<Unit>)  // Swift: trigger: any KotlinTypedFlow<any _KotlinBridgeable>
     * ```
     */
    context(ka: KaSession)
    override fun KaClassType.typeParametersKeptInSwift(): Set<KaTypeParameterSymbol> {
        listElementTypeParameter()?.let { elementTypeParameter ->
            val elementType = typeArguments.getOrNull(symbol.typeParameters.indexOf(elementTypeParameter))?.type
            return if (elementType?.isErasedTypedWrapperElement() == true) emptySet() else setOf(elementTypeParameter)
        }
        val keepsAllArguments = classId in FLOW_CLASS_IDS || // including `Flow<Unit>`, see above
                classId in COLLECTION_CLASS_IDS ||
                SirCustomTypeTranslatorImpl.bridgedRangeElementType(this) != null
        return if (keepsAllArguments) symbol.typeParameters.toSet() else emptySet()
    }

    /**
     * With collections V2, a generic `List` implementation is translated to a typed list that keeps its element type, see [reifiedListType].
     * Returns the type parameter that becomes that element type, `E` in `class MyList<E> : List<E>`.
     * A concrete implementation like `class Names : List<String>` has its own typed list, with no type parameter to keep.
     */
    context(ka: KaSession)
    private fun KaClassType.listElementTypeParameter(): KaTypeParameterSymbol? {
        if (!sirSession.collectionsV2) return null
        val elementType = symbol.defaultType.listSupertype()?.typeArguments?.singleOrNull()?.type
        return (elementType as? KaTypeParameterType)?.symbol
    }

    private val KaType.isCapturedStarProjection: Boolean
        get() = this is KaCapturedType && projection is KaStarTypeProjection

    /** Returns this type, or its supertype, that is a `List` or a `MutableList`, with its type arguments substituted. */
    context(ka: KaSession)
    private fun KaType.listSupertype(): KaClassType? =
        sequence {
            yield(this@listSupertype)
            yieldAll(allSupertypes)
        }.filterIsInstance<KaClassType>().firstOrNull { it.classId in LIST_CLASS_IDS }

    /**
     * Translates `Flow<E>`, or one of its subtypes in [FLOW_CLASS_IDS], to a typed Swift wrapper that keeps `E`:
     * ```kotlin
     * fun take(flow: Flow<String>)  // Swift: flow: any KotlinTypedFlow<String>
     * ```
     * Returns `null` to fall back to the erased `any KotlinFlow`: always for `Flow<*>`,
     * and for elements that can't be translated as [untranslatableTypedWrapper] tells.
     */
    private fun KaUsualClassType.translateTypedFlow(ctx: TypeTranslationCtx): SirType? = sirSession.withSessions {
        val protocol = symbol.toSir().primaryDeclaration as SirProtocol
        val elementType = (typeArguments.singleOrNull() as? KaTypeArgumentWithVariance)?.type ?: return@withSessions null
        val translatedElement = elementType.translateTypedWrapperElement(ctx) ?: return@withSessions ctx.untranslatableTypedWrapper()
        SirType.Origin.ReifiedType.Flow(
            typedProtocol = when (classId) {
                SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedSharedFlow
                MUTABLE_SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableSharedFlow
                STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedStateFlow
                MUTABLE_STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableStateFlow
                else -> KotlinCoroutineSupportModule.kotlinTypedFlow
            },
            typedStruct = when (classId) {
                SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedSharedFlowImpl
                MUTABLE_SHARED_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableSharedFlowImpl
                STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedStateFlowImpl
                MUTABLE_STATE_FLOW_CLASS_ID -> KotlinCoroutineSupportModule.kotlinTypedMutableStateFlowImpl
                else -> KotlinCoroutineSupportModule.kotlinTypedFlowImpl
            },
            elementType = translatedElement,
            erasedType = SirExistentialType(protocols = listOf(protocol to emptyList()), origin = KotlinType(this@translateTypedFlow)),
        ).reifiedType.optionalIfNeeded(this@translateTypedFlow)
    }

    /**
     * Translates the element type of a typed Swift wrapper, a typed flow or a typed list, or returns `null` if it can't be translated.
     */
    context(ka: KaSession)
    private fun KaType.translateTypedWrapperElement(ctx: TypeTranslationCtx): SirType? {
        val elementType = when {
            isErasedTypedWrapperElement() -> ctx.anyRepresentativeType().optionalIfNeeded(this)
            else -> translateType(ctx)
        }
        return elementType.takeUnless { it is SirErrorType || it is SirUnsupportedType }
    }

    /**
     * Returns what a typed Swift wrapper becomes if its element type can't be translated: `null` to fall back to the erased type
     * where the value goes to Swift (KT-85380), and an unsupported type everywhere else, so that a value coming from Swift
     * always proves its element type, see [typeParametersKeptInSwift]:
     * ```kotlin
     * fun produce(): List<Hidden>   // Swift, with collections V2: any List
     * fun take(list: List<Hidden>)  // Swift, with collections V2: unavailable stub, as `list: any List` would accept any list
     * ```
     */
    private fun TypeTranslationCtx.untranslatableTypedWrapper(): SirType? =
        if (currentPosition == SirTypeVariance.COVARIANT) null else SirUnsupportedType

    /**
     * `Flow<Unit>` and `List<Unit>` are exported with an erased element type (KT-85163):
     * ```kotlin
     * fun take(flow: Flow<Unit>)  // Swift: flow: any KotlinTypedFlow<any _KotlinBridgeable>
     * ```
     */
    context(ka: KaSession)
    private fun KaType.isErasedTypedWrapperElement(): Boolean = classId == KaStandardTypeClassIds.UNIT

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
                                if (SirCustomTypeTranslatorImpl.isRangeInterface(kaType.classId)) return@withSessions SirUnsupportedType
                            }

                            if (kaType.classId in FLOW_CLASS_IDS) {
                                kaType.translateTypedFlow(ctx)?.let { return@withSessions it }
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
                    val isSuspendFunctionType = kaType.functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction
                    SirFunctionalType(
                        contextTypes = kaType.contextParameterTypes.map {
                            it.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip())).withEscapingIfNeeded()
                        },
                        parameterTypes = listOfNotNull(
                            kaType.receiverType?.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip()))
                                ?.withEscapingIfNeeded()
                        ) + kaType.parameterTypes
                            .map { it.translateType(ctx.copy(currentPosition = ctx.currentPosition.flip())).withEscapingIfNeeded() },
                        isAsync = isSuspendFunctionType,
                        errorType = isSuspendFunctionType.ifTrue { SirType.any } ?: SirType.never,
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

        val listType = kaType.listSupertype() ?: return null
        val elementArg = listType.typeArguments.singleOrNull() as? KaTypeArgumentWithVariance ?: return null
        // TODO: Consider handling star projections KT-88831
        // A star-projected list implementation, like `MyList<*>`, has a captured star as the element of its list supertype.
        // Like `List<*>`, it's erased, which is safe: a star projection accepts any value.
        if (elementArg.type.isCapturedStarProjection) return null
        val elementType = elementArg.type.resolveUpperBound().takeIf { it is KaClassType }
            ?.translateTypedWrapperElement(ctx)
            ?: return ctx.untranslatableTypedWrapper()

        val erasedType = erasedType(primaryDeclaration, KotlinType(kaType)) ?: return null
        return SirType.Origin.ReifiedType.List(
            typedProtocol = typedListDeclarations.first,
            typedStruct = typedListDeclarations.third,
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

        private val FLOW_CLASS_IDS = listOf(
            FLOW_CLASS_ID,
            SHARED_FLOW_CLASS_ID, MUTABLE_SHARED_FLOW_CLASS_ID,
            STATE_FLOW_CLASS_ID, MUTABLE_STATE_FLOW_CLASS_ID,
        )

        private val COLLECTION_CLASS_IDS = setOf(StandardClassIds.Set, StandardClassIds.Map, StandardClassIds.List)

        private val LIST_CLASS_IDS = setOf(StandardClassIds.List, StandardClassIds.MutableList)
    }
}
