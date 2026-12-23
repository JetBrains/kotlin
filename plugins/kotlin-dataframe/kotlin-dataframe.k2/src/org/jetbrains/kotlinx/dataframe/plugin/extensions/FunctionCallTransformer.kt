package org.jetbrains.kotlinx.dataframe.plugin.extensions

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.contracts.description.EventOccurrencesRange
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.EffectiveVisibility
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.analysis.checkers.fullyExpandedClassId
import org.jetbrains.kotlin.fir.analysis.checkers.typeParameterSymbols
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.buildAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.builder.buildNamedFunctionCopy
import org.jetbrains.kotlin.fir.declarations.builder.buildReceiverParameterCopy
import org.jetbrains.kotlin.fir.declarations.builder.buildRegularClass
import org.jetbrains.kotlin.fir.declarations.builder.buildTypeParameterCopy
import org.jetbrains.kotlin.fir.declarations.builder.buildValueParameter
import org.jetbrains.kotlin.fir.declarations.builder.buildValueParameterCopy
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedCallableDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedClassLikeDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.utils.classId
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.*
import org.jetbrains.kotlin.fir.extensions.FirExtensionApiInternals
import org.jetbrains.kotlin.fir.extensions.FirFunctionCallRefinementExtension
import org.jetbrains.kotlin.fir.references.FirResolvedErrorReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.references.builder.buildResolvedNamedReference
import org.jetbrains.kotlin.fir.resolve.calls.candidate.CallInfo
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.resolve.fqName
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.scopes.FirKotlinScopeProvider
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.id.symbolIdFactory
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildTypeProjectionWithVariance
import org.jetbrains.kotlin.fir.types.impl.FirImplicitAnyTypeRef
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlinx.dataframe.plugin.DataFramePlugin
import org.jetbrains.kotlinx.dataframe.plugin.DataFrameScope
import org.jetbrains.kotlinx.dataframe.plugin.InterpretationErrorReporter
import org.jetbrains.kotlinx.dataframe.plugin.analyzeRefinedCallShape
import org.jetbrains.kotlinx.dataframe.plugin.extensions.impl.PropertyName
import org.jetbrains.kotlinx.dataframe.plugin.extensions.impl.SchemaProperty
import org.jetbrains.kotlinx.dataframe.plugin.impl.*
import org.jetbrains.kotlinx.dataframe.plugin.impl.api.GroupBy
import org.jetbrains.kotlinx.dataframe.plugin.utils.Names
import org.jetbrains.kotlinx.dataframe.plugin.utils.hashToTwoCharString
import org.jetbrains.kotlinx.dataframe.plugin.utils.projectOverDataColumnType
import org.jetbrains.kotlinx.dataframe.plugin.utils.twoDigitHash
import kotlin.math.abs

@OptIn(FirExtensionApiInternals::class)
class FunctionCallTransformer(
    session: FirSession,
    override val isTest: Boolean,
) : FirFunctionCallRefinementExtension(session), KotlinTypeFacade {
    companion object {
        const val DEFAULT_NAME = "DataFrameType"

        fun shouldRefine(callSiteAnnotations: List<FirAnnotation>, symbol: FirNamedFunctionSymbol, session: FirSession): Boolean {
            if (callSiteAnnotations.any { it.fqName(session)?.shortName()?.equals(Name.identifier("DisableInterpretation")) == true }) {
                return false
            }
            if (symbol.resolvedAnnotationClassIds.none { it.shortClassName == Name.identifier("Refine") }) {
                return false
            }
            return true
        }
    }

    /**
     * The DataFrame plugin generates local classes into existing source files. To ensure distinct source elements in these source files, we
     * have to use [custom][KtFakeSourceElementKind.PluginGenerated.Custom] source element kinds.
     */
    private sealed class DataFrameSourceElementKind {
        data class SchemaClass(val name: String) : DataFrameSourceElementKind()
        data class TypeClass(val name: String) : DataFrameSourceElementKind()
        data class PropertiesScopeClass(val name: String) : DataFrameSourceElementKind()
        data object ScopeFunction : DataFrameSourceElementKind() {
            data object ValueParameter : DataFrameSourceElementKind()
        }
    }

    private interface CallTransformer {
        fun interceptOrNull(callInfo: CallInfo, symbol: FirNamedFunctionSymbol, hash: String): CallReturnType?

        /**
         * must still generate let with declared class from interceptOrNull when interpretation fails.
         * it should only return null if later some frontend checker fails compilation in general
         */
        fun transformOrNull(call: FirFunctionCall, originalSymbol: FirNamedFunctionSymbol): FirFunctionCall?
    }

    // also update [ReturnTypeBasedReceiverInjector.SCHEMA_TYPES]
    private val transformers = listOf(
        GroupByCallTransformer(),
        DataFrameCallTransformer(),
        DataRowCallTransformer(),
        ColumnGroupCallTransformer(),
        FrameColumnCallTransformer(),
    )

    override fun intercept(callInfo: CallInfo, symbol: FirNamedFunctionSymbol): CallReturnType? {
        val callSiteAnnotations = (callInfo.callSite as? FirAnnotationContainer)?.annotations ?: emptyList()
        if (!shouldRefine(callSiteAnnotations, symbol, session)) return null

        if (callInfo.containingDeclarations.any { it.hasAnnotationSafe(Names.DISABLE_INTERPRETATION_ANNOTATION, session) }) {
            return null
        }
        // See org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirInlineBodyRegularClassChecker
        if (callInfo.containingDeclarations.lastOrNull() is FirPropertyAccessor) return null
        if (callInfo.containingDeclarations.any { it is FirFunction && it.isInline }) return null
        if (callInfo.containingDeclarations.any { it.symbol.typeParameterSymbols?.isNotEmpty() == true }) return null

        return transformers.firstNotNullOfOrNull { it.interceptOrNull(callInfo, symbol, callInfo.twoDigitHash()) }
    }

    override fun transform(call: FirFunctionCall, originalSymbol: FirNamedFunctionSymbol): FirFunctionCall {
        if (call.calleeReference is FirResolvedErrorReference) return call
        val allReturnTypesAreValid = call.arguments.filterIsInstance<FirAnonymousFunctionExpression>()
            .all { expression ->
                val expectedReturnType = expression.resolvedType
                    .takeIf { it.isSomeFunctionType(session) }
                    ?.let { (it as? ConeClassLikeType)?.returnType(session) }
                    ?: return@all true

                val actualReturnType = expression.anonymousFunction.body?.resolvedType
                    ?: return@all true

                actualReturnType.isSubtypeOf(expectedReturnType)
            }
        if (!allReturnTypesAreValid) return call
        return transformers
            .firstNotNullOfOrNull { it.transformOrNull(call, originalSymbol) }
            ?: call
    }

    override fun ownsSymbol(symbol: FirRegularClassSymbol): Boolean {
        return symbol.anchor != null
    }

    override fun anchorElement(symbol: FirRegularClassSymbol): KtSourceElement {
        return symbol.anchor!!
    }

    override fun restoreSymbol(call: FirFunctionCall, name: Name): FirRegularClassSymbol? {
        val newType = (call.resolvedType.typeArguments.getOrNull(0) as? ConeClassLikeType)?.toRegularClassSymbol()
        return newType?.generatedClasses?.get(name)
    }

    inner class DataSchemaLikeCallTransformer(val dataSchemaLikeClassId: ClassId) : CallTransformer {
        override fun interceptOrNull(callInfo: CallInfo, symbol: FirNamedFunctionSymbol, hash: String): CallReturnType? {
            if (symbol.resolvedReturnType.fullyExpandedClassId(session) != dataSchemaLikeClassId) return null
            // possibly null if explicit receiver type is typealias
            val argument = (callInfo.explicitReceiver?.resolvedType)?.typeArguments?.getOrNull(0)
            val newDataFrameArgument = buildNewTypeArgument(argument, callInfo.name, hash, callInfo.callSite)
            val typeRef = buildResolvedTypeRef {
                coneType = dataSchemaLikeClassId.constructClassLikeType(
                    typeArguments = arrayOf(
                        ConeClassLikeLookupTagWithFixedSymbol(
                            newDataFrameArgument.classId,
                            newDataFrameArgument.symbol
                        ).constructClassType()
                    )
                )
            }
            return CallReturnType(typeRef)
        }

        @OptIn(SymbolInternals::class)
        override fun transformOrNull(call: FirFunctionCall, originalSymbol: FirNamedFunctionSymbol): FirFunctionCall? {
            val callResult =
                analyzeRefinedCallShape<PluginDataFrameSchema>(call, dataSchemaLikeClassId, InterpretationErrorReporter.DEFAULT)
            (val tokens = markers, val dataFrameSchema = result) = callResult ?: return null
            val token = tokens[0]
            val rootSchemaSymbol = token.toClassSymbol()?.resolvedSuperTypes?.get(0)!!.toRegularClassSymbol()!!
            val firstSchema = rootSchemaSymbol.fir
            val dataSchemaApis = materialize(dataFrameSchema ?: PluginDataFrameSchema.EMPTY, call, firstSchema)

            val tokenFir = token.toRegularClassSymbol()!!.fir
            tokenFir.callShapeData = CallShapeData.RefinedType(dataSchemaApis.map { it.scope.symbol }, rootSchemaSymbol)

            return buildScopeFunctionCall(call, originalSymbol, dataSchemaApis, listOf(tokenFir)) { tokenFir.generatedClasses = it }
        }
    }

    inner class DataFrameCallTransformer : CallTransformer by DataSchemaLikeCallTransformer(Names.DF_CLASS_ID)

    inner class DataRowCallTransformer : CallTransformer by DataSchemaLikeCallTransformer(Names.DATA_ROW_CLASS_ID)

    inner class ColumnGroupCallTransformer : CallTransformer by DataSchemaLikeCallTransformer(Names.COLUM_GROUP_CLASS_ID)

    inner class FrameColumnCallTransformer : CallTransformer by DataSchemaLikeCallTransformer(Names.FRAME_COLUMN_CLASS_ID)

    inner class GroupByCallTransformer : CallTransformer {
        override fun interceptOrNull(
            callInfo: CallInfo,
            symbol: FirNamedFunctionSymbol,
            hash: String,
        ): CallReturnType? {
            if (symbol.resolvedReturnType.fullyExpandedClassId(session) != Names.GROUP_BY_CLASS_ID) return null
            val keys = buildNewTypeArgument(null, Name.identifier("Key"), hash, callInfo.callSite)
            val group = buildNewTypeArgument(null, Name.identifier("Group"), hash, callInfo.callSite)
            val typeRef = buildResolvedTypeRef {
                coneType = Names.GROUP_BY_CLASS_ID.constructClassLikeType(
                    typeArguments = arrayOf(
                        ConeClassLikeLookupTagWithFixedSymbol(keys.classId, keys.symbol).constructClassType(),
                        ConeClassLikeLookupTagWithFixedSymbol(group.classId, group.symbol).constructClassType(),
                    )
                )
            }
            return CallReturnType(typeRef)
        }

        @OptIn(SymbolInternals::class)
        override fun transformOrNull(call: FirFunctionCall, originalSymbol: FirNamedFunctionSymbol): FirFunctionCall? {
            val callResult = analyzeRefinedCallShape<GroupBy>(call, Names.GROUP_BY_CLASS_ID, InterpretationErrorReporter.DEFAULT)
            (val rootMarkers = markers, val groupBy = result) = callResult ?: return null

            val keyMarker = rootMarkers[0]
            val groupMarker = rootMarkers[1]

            val [keySchema, groupSchema] = if (groupBy != null) {
                val keySchema = groupBy.keys
                val groupSchema = groupBy.groups
                keySchema to groupSchema
            } else {
                PluginDataFrameSchema.EMPTY to PluginDataFrameSchema.EMPTY
            }

            val keysRootSchemaSymbol = keyMarker.toClassSymbol()?.resolvedSuperTypes?.get(0)?.toRegularClassSymbol()!!
            val groupsRootSchemaSymbol = groupMarker.toClassSymbol()?.resolvedSuperTypes?.get(0)?.toRegularClassSymbol()!!
            val firstSchema = keysRootSchemaSymbol.fir
            val firstSchema1 = groupsRootSchemaSymbol.fir

            val keyApis = materialize(keySchema, call, firstSchema, "Key")
            val groupApis = materialize(groupSchema, call, firstSchema1, "Group", i = keyApis.size)

            val groupToken = keyMarker.toRegularClassSymbol()!!.fir
            groupToken.callShapeData = CallShapeData.RefinedType(keyApis.map { it.scope.symbol }, keysRootSchemaSymbol)

            val keyToken = groupMarker.toRegularClassSymbol()!!.fir
            keyToken.callShapeData = CallShapeData.RefinedType(groupApis.map { it.scope.symbol }, groupsRootSchemaSymbol)

            return buildScopeFunctionCall(
                call,
                originalSymbol,
                keyApis + groupApis,
                additionalDeclarations = listOf(groupToken, keyToken)
            ) {
                keyToken.generatedClasses = it
            }
        }
    }

    private fun buildNewTypeArgument(argument: ConeTypeProjection?, name: Name, hash: String, callSite: FirElement): FirRegularClass {
        val suggestedName = if (argument == null) {
            "${name.asTokenName()}_$hash"
        } else {
            when (argument) {
                is ConeStarProjection -> {
                    "${name.asTokenName()}_$hash"
                }
                is ConeKotlinTypeProjection -> {
                    val titleCase = argument.type.classId?.shortClassName
                        ?.identifierOrNullIfSpecial?.titleCase()
                        ?.substringBeforeLast("_")
                        ?: DEFAULT_NAME
                    "${titleCase}_$hash"
                }
            }
        }
        val tokenId = nextName("${suggestedName}I")
        val token = buildSchema(tokenId, callSite)

        val dataFrameTypeId = nextName(suggestedName)
        val dataFrameTypeSource = callSite.source?.fakeElement(
            KtFakeSourceElementKind.PluginGenerated.Custom(
                DataFrameSourceElementKind.TypeClass(dataFrameTypeId.relativeClassName.asString()),
            ),
        )

        val dataFrameType = buildRegularClass {
            moduleData = session.moduleData
            source = dataFrameTypeSource
            resolvePhase = FirResolvePhase.BODY_RESOLVE
            origin = FirDeclarationOrigin.Plugin(DataFramePlugin)
            status = FirResolvedClassLikeDeclarationStatusImpl(Visibilities.Local, ABSTRACT, Local)
            deprecationsProvider = EmptyDeprecationsProvider
            classKind = ClassKind.CLASS
            scopeProvider = FirKotlinScopeProvider()
            superTypeRefs += buildResolvedTypeRef {
                coneType = ConeClassLikeLookupTagWithFixedSymbol(tokenId, token.symbol).constructClassType()
            }

            this.name = dataFrameTypeId.shortClassName
            this.symbol = FirRegularClassSymbol(session.symbolIdFactory.sourceBasedOrUnique(dataFrameTypeSource), dataFrameTypeId)
        }
        return dataFrameType
    }

    private fun nextName(s: String) = ClassId(CallableId.PACKAGE_FQ_NAME_FOR_LOCAL, FqName(s), true)

    private fun Name.asTokenName() = identifierOrNullIfSpecial?.titleCase() ?: DEFAULT_NAME

    @OptIn(SymbolInternals::class)
    private fun buildScopeFunctionCall(
        call: FirFunctionCall,
        originalSymbol: FirNamedFunctionSymbol,
        dataSchemaApis: List<DataSchemaApi>,
        additionalDeclarations: List<FirRegularClass>,
        saveGeneratedClasses: (Map<Name, FirRegularClassSymbol>) -> Unit,
    ): FirFunctionCall {

        val explicitReceiver = call.explicitReceiver
        val receiverType = explicitReceiver?.resolvedType
        val returnType = call.resolvedType
        val scopeFunction = if (explicitReceiver != null) findLet() else findRun()

        // original call is inserted later
        call.transformCalleeReference(object : FirTransformer<Nothing?>() {
            override fun <E : FirElement> transformElement(element: E, data: Nothing?): E {
                return if (element is FirResolvedNamedReference) {
                    @Suppress("UNCHECKED_CAST")
                    buildResolvedNamedReference {
                        this.name = element.name
                        this.source = element.source
                        resolvedSymbol = originalSymbol
                    } as E
                } else {
                    element
                }
            }
        }, null)

        val callExplicitReceiver = call.explicitReceiver
        val callDispatchReceiver = call.dispatchReceiver
        val callExtensionReceiver = call.extensionReceiver
        // our own generated let/run function that takes care of the return value status correctly
        val generatedScopeFunctionSymbol = generatedScopeFunctionSymbolFor(scopeFunction, originalSymbol)

        val allLocalClasses = buildList {
            dataSchemaApis.asReversed().forEach {
                this += it.schema
                this += it.scope
            }
            addAll(additionalDeclarations)
        }
        allLocalClasses.forEach {
            it.anchor = call.source
        }
        saveGeneratedClasses(allLocalClasses.associate { it.name to it.symbol })

        val argument = buildAnonymousFunctionExpression {
            isTrailingLambda = true

            val originSource = call.arguments
                .firstNotNullOfOrNull { it as? FirAnonymousFunctionExpression }
                ?.anonymousFunction
                ?.source
                ?: call.source

            val functionSource = originSource?.fakeElement(
                KtFakeSourceElementKind.PluginGenerated.Custom(DataFrameSourceElementKind.ScopeFunction),
            )

            val fSymbol = FirAnonymousFunctionSymbol(session.symbolIdFactory.sourceBasedOrUnique(functionSource))
            val target = FirFunctionTarget(null, isLambda = true)
            anonymousFunction = buildAnonymousFunction {
                source = functionSource
                resolvePhase = FirResolvePhase.BODY_RESOLVE
                moduleData = session.moduleData
                origin = FirDeclarationOrigin.Plugin(DataFramePlugin)
                status = FirResolvedCallableDeclarationStatusImpl(Visibilities.Local, FINAL, Local)
                deprecationsProvider = EmptyDeprecationsProvider
                returnTypeRef = buildResolvedTypeRef {
                    coneType = returnType
                }
                val parameterSymbol = receiverType?.let {
                    val itName = Name.identifier("it")
                    val parameterSource = functionSource?.fakeElement(
                        KtFakeSourceElementKind.PluginGenerated.Custom(DataFrameSourceElementKind.ScopeFunction.ValueParameter),
                    )
                    val parameterSymbol = FirValueParameterSymbol(session.symbolIdFactory.sourceBasedOrUnique(parameterSource))
                    valueParameters += buildValueParameter {
                        source = parameterSource
                        moduleData = session.moduleData
                        origin = FirDeclarationOrigin.Plugin(DataFramePlugin)
                        returnTypeRef = buildResolvedTypeRef {
                            coneType = receiverType
                        }
                        this.name = itName
                        this.symbol = parameterSymbol
                        containingDeclarationSymbol = fSymbol
                        isCrossinline = false
                        isNoinline = false
                        isVararg = false
                    }
                    parameterSymbol
                }
                body = buildBlock {
                    this.coneTypeOrNull = returnType
                    statements += allLocalClasses
                    statements += buildReturnExpression {
                        if (parameterSymbol != null) {
                            val itPropertyAccess = buildPropertyAccessExpression {
                                coneTypeOrNull = receiverType
                                calleeReference = buildResolvedNamedReference {
                                    name = parameterSymbol.name
                                    resolvedSymbol = parameterSymbol
                                }
                            }
                            if (callDispatchReceiver != null) {
                                call.replaceDispatchReceiver(itPropertyAccess)
                            }
                            call.replaceExplicitReceiver(itPropertyAccess)
                            if (callExtensionReceiver != null) {
                                call.replaceExtensionReceiver(itPropertyAccess)
                            }
                        }

                        result = call
                        this.target = target
                    }
                }
                this.symbol = fSymbol
                isLambda = true
                hasExplicitParameterList = false
                typeRef = buildResolvedTypeRef {
                    coneType = if (receiverType != null) {
                        StandardClassIds.FunctionN(1).constructClassLikeType(
                            typeArguments = arrayOf(receiverType, returnType)
                        )
                    } else {
                        StandardClassIds.FunctionN(0).constructClassLikeType(
                            typeArguments = arrayOf(returnType)
                        )
                    }
                }
                invocationKind = EventOccurrencesRange.EXACTLY_ONCE
                inlineStatus = InlineStatus.Inline
            }.also {
                target.bind(it)
            }
        }

        val newCall1 = buildFunctionCall {
            // source = call.source makes IDE navigate to `let` declaration.
            // A fake source is still needed: checkers report type mismatches of the whole expression on it, KDF#1490
            source = call.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default)
            this.coneTypeOrNull = returnType
            if (receiverType != null) {
                typeArguments += buildTypeProjectionWithVariance {
                    typeRef = buildResolvedTypeRef {
                        coneType = receiverType
                    }
                    variance = Variance.INVARIANT
                }
            }

            typeArguments += buildTypeProjectionWithVariance {
                typeRef = buildResolvedTypeRef {
                    coneType = returnType
                }
                variance = Variance.INVARIANT
            }
            dispatchReceiver = null
            this.explicitReceiver = callExplicitReceiver
            extensionReceiver = callExtensionReceiver ?: callDispatchReceiver
            argumentList = buildResolvedArgumentList(
                original = null,
                linkedMapOf(argument to generatedScopeFunctionSymbol.valueParameterSymbols[0].fir)
            )
            calleeReference = buildResolvedNamedReference {
                // fir2ir takes the start offset of a call from its callee reference and the end offset from the call itself,
                // so both need a source to produce valid IR offsets
                source = call.calleeReference.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default)
                this.name = scopeFunction.name
                resolvedSymbol = generatedScopeFunctionSymbol
            }
        }
        return newCall1
    }

    /**
     * Return value checker sees the generated `let`/`run` call instead of the refined call.
     * It cannot look through `returnsResultOf` contract of `let`/`run`, because the generated lambda has no control flow graph.
     * So we call a copy of [scopeFunction] that has no contract, and has the same [ReturnValueStatus] as [originalSymbol].
     */
    private fun generatedScopeFunctionSymbolFor(
        scopeFunction: FirNamedFunctionSymbol,
        originalSymbol: FirNamedFunctionSymbol,
    ): FirNamedFunctionSymbol {
        // The checker looks at the annotations in addition to the status, so they must be taken into account here
        val hasIgnorableReturnAnnotation = session.mustUseReturnValueStatusComponent
            .hasIgnorableLikeAnnotation(
                originalSymbol.resolvedAnnotationClassIds,
            )
        val newReturnValueStatus =
            if (hasIgnorableReturnAnnotation) {
                ReturnValueStatus.ExplicitlyIgnorable
            } else {
                originalSymbol.resolvedStatus.returnValueStatus
            }
        return scopeFunctionCopiesCache.getValue(scopeFunction to newReturnValueStatus)
    }

    /**
     * Copies of `let`/`run` by the original function and the [ReturnValueStatus] of the copy, see [generatedScopeFunctionSymbolFor].
     */
    private val scopeFunctionCopiesCache =
        session.firCachesFactory.createCache<Pair<FirNamedFunctionSymbol, ReturnValueStatus>, _> { [scopeFunction, newReturnValueStatus] ->
            copyScopeFunction(scopeFunction, newReturnValueStatus)
        }

    /**
     * Creates a copy of `let`/`run` by the original function and the [ReturnValueStatus] of the copy, see [generatedScopeFunctionSymbolFor].
     *
     * The copy keeps the origin, container source and annotations (`@InlineOnly`) of [scopeFunction],
     * so for the backend it is the same library function.
     */
    private fun copyScopeFunction(scopeFunction: FirNamedFunctionSymbol, newReturnValueStatus: ReturnValueStatus): FirNamedFunctionSymbol {
        @OptIn(SymbolInternals::class)
        val original = scopeFunction.fir
        val symbolCopy = FirNamedFunctionSymbol(session.symbolIdFactory.unique(), scopeFunction.callableId)

        val typeParametersCopy = original.typeParameters.map { typeParameter ->
            buildTypeParameterCopy(typeParameter) {
                symbol = FirTypeParameterSymbol()
                containingDeclarationSymbol = symbolCopy
            }
        }
        // Types in the signature must refer to the new type parameters, otherwise fir2ir fails to find them
        val substitutor = substitutorByMap(
            substitution = original.typeParameters.zip(typeParametersCopy)
                .associate { [old, new] ->
                    old.symbol to new.symbol.defaultType
                },
            useSiteSession = session,
        )

        fun FirTypeRef.substitute(): FirTypeRef = withReplacedConeType(substitutor.substituteOrNull(coneType))

        return buildNamedFunctionCopy(original) {
            symbol = symbolCopy
            status = original.status.copy(returnValueStatus = newReturnValueStatus)
            contractDescription = null
            typeParameters.clear()
            typeParameters += typeParametersCopy
            returnTypeRef = original.returnTypeRef.substitute()
            receiverParameter = original.receiverParameter?.let { receiver ->
                buildReceiverParameterCopy(receiver) {
                    symbol = FirReceiverParameterSymbol()
                    containingDeclarationSymbol = symbolCopy
                    typeRef = receiver.typeRef.substitute()
                }
            }
            valueParameters.clear()
            original.valueParameters.mapTo(valueParameters) { parameter ->
                buildValueParameterCopy(parameter) {
                    symbol = FirValueParameterSymbol()
                    containingDeclarationSymbol = symbolCopy
                    returnTypeRef = parameter.returnTypeRef.substitute()
                }
            }
        }.symbol
    }

    private fun materialize(
        dataFrameSchema: PluginDataFrameSchema,
        call: FirFunctionCall,
        firstSchema: FirRegularClass,
        prefix: String = "",
        i: Int = 0,
    ): List<DataSchemaApi> {
        var i = i
        val dataSchemaApis = mutableListOf<DataSchemaApi>()
        val usedNames = mutableMapOf<String, Int>()
        fun PluginDataFrameSchema.materialize(
            schema: FirRegularClass? = null,
            suggestedName: String? = null,
        ): DataSchemaApi {
            val schema = if (schema != null) {
                schema
            } else {
                requireNotNull(suggestedName)
                val uniqueSuffix = usedNames.compute(suggestedName) { _, i -> (i ?: 0) + 1 }
                val name = nextName(suggestedName + uniqueSuffix)
                buildSchema(name, call)
            }

            val scopeId = ClassId(CallableId.PACKAGE_FQ_NAME_FOR_LOCAL, FqName("DataFramePropertiesScope${i++}"), true)
            val scopeSource = call.source?.fakeElement(
                KtFakeSourceElementKind.PluginGenerated.Custom(
                    DataFrameSourceElementKind.PropertiesScopeClass(scopeId.relativeClassName.asString()),
                ),
            )

            val scope = buildRegularClass {
                moduleData = session.moduleData
                source = scopeSource
                resolvePhase = FirResolvePhase.BODY_RESOLVE
                origin = FirDeclarationOrigin.Plugin(DataFrameScope)
                status = FirResolvedClassLikeDeclarationStatusImpl(Visibilities.Local, Modality.FINAL, EffectiveVisibility.Local)
                deprecationsProvider = EmptyDeprecationsProvider
                classKind = ClassKind.CLASS
                scopeProvider = FirKotlinScopeProvider()
                superTypeRefs += FirImplicitAnyTypeRef(null)

                this.name = scopeId.shortClassName
                this.symbol = FirRegularClassSymbol(session.symbolIdFactory.sourceBasedOrUnique(scopeSource), scopeId)
            }

            val properties = columns().map {
                fun PluginDataFrameSchema.materialize(column: SimpleCol): DataSchemaApi {
                    val text = call.source?.text ?: call.calleeReference.name
                    val name =
                        "${column.name.titleCase()}_${hashToTwoCharString(abs(text.hashCode()))}"
                    return materialize(suggestedName = "$prefix$name")
                }

                when (it) {
                    is SimpleColumnGroup -> {
                        val nestedSchema = PluginDataFrameSchema(it.columns()).materialize(it)
                        val columnsContainerReturnType =
                            Names.COLUM_GROUP_CLASS_ID.constructClassLikeType(
                                typeArguments = arrayOf(nestedSchema.schema.defaultType())
                            )

                        val dataRowReturnType = Names.DATA_ROW_CLASS_ID.constructClassLikeType(
                            typeArguments = arrayOf(nestedSchema.schema.defaultType())
                        )

                        SchemaProperty(schema.defaultType(), PropertyName.of(it.name), dataRowReturnType, columnsContainerReturnType)
                    }

                    is SimpleFrameColumn -> {
                        val nestedClassMarker = PluginDataFrameSchema(it.columns()).materialize(it)
                        val frameColumnReturnType = Names.DF_CLASS_ID.constructClassLikeType(
                            typeArguments = arrayOf(nestedClassMarker.schema.defaultType())
                        )

                        SchemaProperty(
                            marker = schema.defaultType(),
                            propertyName = PropertyName.of(it.name),
                            dataRowReturnType = frameColumnReturnType,
                            columnContainerReturnType = frameColumnReturnType.projectOverDataColumnType()
                        )
                    }

                    is SimpleDataColumn -> SchemaProperty(
                        marker = schema.defaultType(),
                        propertyName = PropertyName.of(it.name),
                        dataRowReturnType = it.type.coneType,
                        columnContainerReturnType = it.type.coneType.projectOverDataColumnType()
                    )
                }
            }
            schema.callShapeData = CallShapeData.Schema(properties)
            scope.callShapeData = CallShapeData.Scope(properties, call.calleeReference.source)
            val schemaApi = DataSchemaApi(schema, scope)
            dataSchemaApis.add(schemaApi)
            return schemaApi
        }

        dataFrameSchema.materialize(firstSchema)
        return dataSchemaApis
    }

    data class DataSchemaApi(val schema: FirRegularClass, val scope: FirRegularClass)

    private fun buildSchema(tokenId: ClassId, anchorElement: FirElement): FirRegularClass {
        val tokenSource = anchorElement.source?.fakeElement(
            KtFakeSourceElementKind.PluginGenerated.Custom(
                DataFrameSourceElementKind.SchemaClass(tokenId.relativeClassName.asString()),
            ),
        )

        val token = buildRegularClass {
            moduleData = session.moduleData
            source = tokenSource
            resolvePhase = FirResolvePhase.BODY_RESOLVE
            origin = FirDeclarationOrigin.Plugin(DataFramePlugin)
            status = FirResolvedClassLikeDeclarationStatusImpl(Visibilities.Local, Modality.ABSTRACT, EffectiveVisibility.Local)
            deprecationsProvider = EmptyDeprecationsProvider
            classKind = ClassKind.CLASS
            scopeProvider = FirKotlinScopeProvider()
            superTypeRefs += FirImplicitAnyTypeRef(null)

            name = tokenId.shortClassName
            this.symbol = FirRegularClassSymbol(session.symbolIdFactory.sourceBasedOrUnique(tokenSource), tokenId)
        }
        return token
    }

    private fun findLet(): FirNamedFunctionSymbol {
        return session.symbolProvider.getTopLevelFunctionSymbols(FqName("kotlin"), Name.identifier("let")).first()
    }

    private fun findRun(): FirNamedFunctionSymbol {
        return session.symbolProvider.getTopLevelFunctionSymbols(FqName("kotlin"), Name.identifier("run"))
            .first { it.typeParameterSymbols.size == 1 }
    }

    private fun String.titleCase() = replaceFirstChar { it.uppercaseChar() }
}
