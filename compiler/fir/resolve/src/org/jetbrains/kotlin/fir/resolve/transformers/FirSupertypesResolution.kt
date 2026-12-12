/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.classId
import org.jetbrains.kotlin.fir.declarations.utils.expandedConeType
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.expressions.FirStatement
import org.jetbrains.kotlin.fir.extensions.*
import org.jetbrains.kotlin.fir.extensions.replSnippetResolveExtension
import org.jetbrains.kotlin.fir.resolve.*
import org.jetbrains.kotlin.fir.resolve.SupertypeSupplier
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeTypeParameterSupertype
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeUnionTypeInSupertype
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.LocalClassesNavigationInfo
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.createImportingScopes
import org.jetbrains.kotlin.fir.scopes.getNestedClassifierScope
import org.jetbrains.kotlin.fir.scopes.impl.FirMemberTypeParameterScope
import org.jetbrains.kotlin.fir.scopes.impl.isCompilerGeneratedCompanion
import org.jetbrains.kotlin.fir.scopes.impl.nestedClassifierScope
import org.jetbrains.kotlin.fir.scopes.impl.wrapNestedClassifierScopeWithSubstitutionForSuperType
import org.jetbrains.kotlin.fir.scopes.impl.wrapNestedClassifierScopeWithoutSubstitution
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReplSnippetSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeAliasSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.impl.FirImplicitBuiltinTypeRef
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.fir.visitors.FirDefaultVisitor
import org.jetbrains.kotlin.fir.visitors.transformSingle
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.applyIf
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

class FirSupertypeResolverProcessor(session: FirSession, scopeSession: ScopeSession) : FirTransformerBasedResolveProcessor(
    session, scopeSession, FirResolvePhase.SUPER_TYPES
) {
    override val transformer: FirSupertypeResolverTransformer = FirSupertypeResolverTransformer(session, scopeSession)
}

class FirSupertypeResolverTransformer(
    override val session: FirSession,
    scopeSession: ScopeSession,
) : FirAbstractPhaseTransformer<Any?>(FirResolvePhase.SUPER_TYPES) {
    private val supertypeComputationSession = SupertypeComputationSession()

    private val supertypeResolverVisitor = FirSupertypeResolverVisitor(session, supertypeComputationSession, scopeSession)
    private val applySupertypesTransformer = FirApplySupertypesTransformer(supertypeComputationSession, session, scopeSession)

    override fun <E : FirElement> transformElement(element: E, data: Any?): E {
        return element
    }

    override fun transformFile(file: FirFile, data: Any?): FirFile {
        checkSessionConsistency(file)
        return withFileAnalysisExceptionWrapping(file) {
            file.accept(supertypeResolverVisitor, null)
            supertypeComputationSession.breakLoops(session, supertypeResolverVisitor.localClassesNavigationInfo, supertypeResolverVisitor)
            file.transform(applySupertypesTransformer, null)
        }
    }
}

fun <F : FirClassLikeDeclaration> F.runSupertypeResolvePhaseForLocalClass(
    session: FirSession,
    scopeSession: ScopeSession,
    currentScopeList: List<FirScope>,
    localClassesNavigationInfo: LocalClassesNavigationInfo,
    useSiteFile: FirFile,
    containingDeclarations: List<FirDeclaration>,
): F {
    @OptIn(FirImplementationDetail::class)
    val supertypeComputationSession = session.jumpingPhaseComputationSessionForLocalClassesProvider.superTypesPhaseSession()
    val supertypeResolverVisitor = FirSupertypeResolverVisitor(
        session, supertypeComputationSession, scopeSession,
        currentScopeList.toPersistentList(),
        localClassesNavigationInfo,
        useSiteFile,
        containingDeclarations,
    )

    this.accept(supertypeResolverVisitor, null)
    supertypeComputationSession.breakLoops(session, localClassesNavigationInfo, supertypeResolverVisitor)

    val applySupertypesTransformer = FirApplySupertypesTransformer(supertypeComputationSession, session, scopeSession)
    return this.transform<F, Nothing?>(applySupertypesTransformer, null)
}

private class FirApplySupertypesTransformer(
    private val supertypeComputationSession: SupertypeComputationSession,
    private val session: FirSession,
    private val scopeSession: ScopeSession,
) : FirTransformer<Any?>() {

    override fun <E : FirElement> transformElement(element: E, data: Any?): E {
        return element
    }

    private fun transformDeclarationContent(declaration: FirDeclaration, data: Any?): FirDeclaration {
        return declaration.transformChildren(this, data) as FirDeclaration
    }

    override fun transformFile(file: FirFile, data: Any?): FirFile {
        return withFileAnalysisExceptionWrapping(file) {
            transformDeclarationContent(file, null) as FirFile
        }
    }

    override fun transformReplSnippet(replSnippet: FirReplSnippet, data: Any?): FirReplSnippet {
        return transformDeclarationContent(replSnippet, null) as FirReplSnippet
    }

    override fun transformRegularClass(regularClass: FirRegularClass, data: Any?): FirStatement {
        applyResolvedSupertypesToClass(regularClass)
        val result = transformDeclarationContent(regularClass, null) as FirRegularClass

        // If the companion object was generated by the compiler, it needs to have it's supertypes resolved just like any other class.
        // This allows additional supertypes to be added by compiler plugins as needed.
        val companionObjectSymbol = result.companionObjectSymbol
        if (companionObjectSymbol?.isCompilerGeneratedCompanion() == true) {
            companionObjectSymbol.fir.transformSingle(this, data)
        }
        return result
    }

    private fun applyResolvedSupertypesToClass(firClass: FirClass) {
        val resolvedSupertypeRefs = supertypeComputationSession.getResolvedSupertypeRefs(firClass)
        // Extensions may add supertypes even when every existing supertype was already resolved (i.e. implicit Enum<E> supertype).
        // KT-88578
        val hasGeneratedSupertypes = resolvedSupertypeRefs.size != firClass.superTypeRefs.size
        if (
            hasGeneratedSupertypes ||
            firClass.superTypeRefs.any { it !is FirResolvedTypeRef || it is FirImplicitBuiltinTypeRef }
        ) {
            val supertypeRefs = resolvedSupertypeRefs
                .map { supertypeComputationSession.expandTypealiasInPlace(it, session, isClassSupertype = true) }
            firClass.replaceSuperTypeRefs(supertypeRefs)
        }

        session.platformSupertypeUpdater?.updateSupertypesIfNeeded(firClass, scopeSession)
    }


    override fun transformAnonymousObject(anonymousObject: FirAnonymousObject, data: Any?): FirStatement {
        applyResolvedSupertypesToClass(anonymousObject)

        return anonymousObject.transformChildren(this, data) as FirAnonymousObject
    }

    override fun transformTypeAlias(typeAlias: FirTypeAlias, data: Any?): FirStatement {
        if (typeAlias.expandedTypeRef is FirResolvedTypeRef) {
            return typeAlias
        }
        val resolvedTypeRef = supertypeComputationSession.getResolvedExpandedTypeRef(typeAlias)
        val resolvedExpandedTypeRef = supertypeComputationSession.expandTypealiasInPlace(
            resolvedTypeRef,
            session,
            isClassSupertype = false,
        )
        typeAlias.replaceExpandedTypeRef(resolvedExpandedTypeRef)
        return typeAlias
    }
}

private fun FirClassLikeDeclaration.typeParametersScope(): FirScope? {
    if (typeParameters.isEmpty()) return null
    return FirMemberTypeParameterScope(this)
}

private fun createOtherScopesForNestedClassesOrCompanion(
    klass: FirClass,
    session: FirSession,
    scopeSession: ScopeSession,
    supertypeSupplier: SupertypeSupplier,
    withCompanionScopes: Boolean,
    forStaticNestedClass: Boolean,
    forNestedTypeAlias: Boolean,
): Collection<FirScope> {
    // We keep the substitution when the owner is an object: a supertype `Inner()` of a static nested class
    // of `object O : A<String>()` gets `O` as its outer receiver, so its outer arguments are known (`A<String>`).
    // BODY_RESOLVE does the same (see BodyResolveContext, `isSingleton`), but the TYPES phase doesn't yet
    // (see FirTypeResolveTransformer.withClassScopes), so type references in the same position are reported, see KT-92505.
    val wrapWithoutSubstitution = forStaticNestedClass &&
            klass.classKind != OBJECT &&
            session.languageVersionSettings.supportsFeature(ImprovedTypeParameterCapturing)
    // The expansion of a nested type alias sees the classifiers inherited from the supertypes of its owner with their
    // substitution: `typealias TA = Inner` in `class C : A<String>()` expands to `A<String>.Inner`.
    // A type parameter of the owner that the substitution brings in (`class D<R> : A<R>()`) is captured by the expansion,
    // which FirAnyTypeAliasChecker reports as TYPEALIAS_EXPANSION_CAPTURES_OUTER_TYPE_PARAMETERS.
    // The type parameters of the owner aren't in scope, and its own nested classifiers are still seen without substitution.
    val wrapSuperTypesWithoutSubstitution = wrapWithoutSubstitution && !forNestedTypeAlias
    return mutableListOf<FirScope>().apply {
        // Note: from higher priority to lower priority
        // See also: BodyResolveContext.withScopesForClass
        addIfNotNull(session.nestedClassifierScope(klass)?.applyIf(wrapWithoutSubstitution) { wrapNestedClassifierScopeWithoutSubstitution() })
        if (withCompanionScopes) {
            val companionObjects = klass.declarations.filterIsInstance<FirRegularClass>().filter { it.isCompanion }
            for (companionObject in companionObjects) {
                addIfNotNull(session.nestedClassifierScope(companionObject))
            }
        }
        lookupSuperTypes(
            klass,
            lookupInterfaces = false, deep = true, substituteTypes = true, useSiteSession = session,
            supertypeSupplier = supertypeSupplier
        ).mapNotNullTo(this) {
            val superTypeNestedClassifierScope = it.lookupTag.getNestedClassifierScope(session, scopeSession)
            if (wrapSuperTypesWithoutSubstitution) {
                superTypeNestedClassifierScope?.wrapNestedClassifierScopeWithoutSubstitution()
            } else {
                superTypeNestedClassifierScope?.wrapNestedClassifierScopeWithSubstitutionForSuperType(it, session)
            }
        }
        // The type parameters scope has already been
        // added by this time;
        // See: prepareScopes()
    }
}

open class FirSupertypeResolverVisitor(
    private val session: FirSession,
    private val supertypeComputationSession: SupertypeComputationSession,
    scopeSession: ScopeSession,
    scopeForLocalClass: PersistentList<FirScope>? = null,
    val localClassesNavigationInfo: LocalClassesNavigationInfo? = null,
    @property:PrivateForInline var useSiteFile: FirFile? = null,
    containingDeclarations: List<FirDeclaration> = emptyList(),
) : FirDefaultVisitor<Unit, Any?>() {
    private val supertypeGenerationExtensions = session.extensionService.supertypeGenerators

    @PrivateForInline
    val classDeclarationsStack: ArrayDeque<FirClass> = ArrayDeque()

    @PrivateForInline
    var replSnippet: FirReplSnippet? = null

    private val scopeProvider = SupertypeResolverScopeProvider(scopeSession, scopeForLocalClass)

    init {
        containingDeclarations.forEach {
            if (it is FirClass) {
                @OptIn(PrivateForInline::class)
                classDeclarationsStack.add(it)
            }
        }
    }

    @OptIn(PrivateForInline::class)
    inline fun <R> withFile(file: FirFile, block: () -> R): R {
        val oldFile = useSiteFile
        try {
            useSiteFile = file
            return block()
        } finally {
            useSiteFile = oldFile
        }
    }

    override fun visitElement(element: FirElement, data: Any?) {}

    /**
     * Resolve all super types. [outerClass] is used as an outer scope for nested class or companion
     */
    protected open fun resolveAllSupertypesForOuterClass(outerClass: FirClass) {
        resolveAllSupertypes(outerClass, outerClass.superTypeRefs)
    }

    private fun resolveAllSupertypes(
        classLikeDeclaration: FirClassLikeDeclaration,
        supertypeRefs: List<FirTypeRef>,
        visited: MutableSet<FirClassLikeDeclaration> = mutableSetOf(),
    ) {
        if (!visited.add(classLikeDeclaration)) return
        val supertypes: List<ConeKotlinType> =
            resolveSpecificClassLikeSupertypes(classLikeDeclaration, supertypeRefs, resolveRecursively = true).map { it.coneType }

        for (supertype in supertypes) {
            if (supertype !is ConeClassLikeType) continue
            val supertypeModuleSession = supertype.toSymbol(session)?.moduleData?.session ?: continue
            val fir = supertype.lookupTag.toSymbol(supertypeModuleSession)?.fir ?: continue
            resolveAllSupertypes(fir, supertypeComputationSession.supertypeRefs(fir, session), visited)
        }
    }

    private fun resolveSpecificClassLikeSupertypes(
        classLikeDeclaration: FirClassLikeDeclaration,
        resolveSuperTypeRefs: (FirSpecificTypeResolverTransformer, TypeResolutionConfiguration) -> List<FirResolvedTypeRef>,
    ): List<FirResolvedTypeRef> {
        when (val status = supertypeComputationSession.getSupertypesComputationStatus(classLikeDeclaration)) {
            is SupertypeComputationStatus.Computed -> return status.supertypeRefs
            is SupertypeComputationStatus.Computing -> return listOf(
                createErrorTypeRef(
                    classLikeDeclaration.source,
                    "Loop in supertype definition for ${classLikeDeclaration.symbol.classId}",
                    if (classLikeDeclaration is FirTypeAlias) DiagnosticKind.RecursiveTypealiasExpansion else DiagnosticKind.LoopInSupertype
                )
            )
            SupertypeComputationStatus.NotComputed -> {}
        }

        supertypeComputationSession.startComputingSupertypes(classLikeDeclaration)

        val resolvedTypesRefs = useSpecificTypeResolverOn(classLikeDeclaration, expandUnionComponents = false, resolveSuperTypeRefs)

        supertypeComputationSession.storeSupertypes(classLikeDeclaration, resolvedTypesRefs)
        return resolvedTypesRefs
    }

    @OptIn(PrivateForInline::class)
    internal fun <T> useSpecificTypeResolverOn(
        classLikeDeclaration: FirClassLikeDeclaration,
        expandUnionComponents: Boolean,
        resolveSuperTypeRefs: (FirSpecificTypeResolverTransformer, TypeResolutionConfiguration) -> T,
    ): T {
        val scopes = scopeProvider.prepareOuterScopes(classLikeDeclaration, forStaticNestedClass = false)

        // Only the components of unions are expanded, as the session may not know the expansions of other type aliases yet
        val transformer = FirSpecificTypeResolverTransformer(
            session,
            supertypeSupplier = supertypeComputationSession.supertypesSupplier,
            expandTypeAliases = false,
            expandUnionComponents = expandUnionComponents,
        )

        val newUseSiteFile =
            if (classLikeDeclaration.isLocal) useSiteFile
            else session.firProvider.getFirClassifierContainerFileIfAny(classLikeDeclaration.symbol)

        return resolveSuperTypeRefs(
            transformer,
            TypeResolutionConfiguration(scopes, classDeclarationsStack, newUseSiteFile),
        )
    }

    private fun visitDeclarationContent(declaration: FirDeclaration, data: Any?) {
        declaration.acceptChildren(this, data)
    }

    inline fun <T> withClass(firClass: FirClass, body: () -> T): T {
        @OptIn(PrivateForInline::class)
        return withClassDeclarationCleanup(classDeclarationsStack, firClass) {
            body()
        }
    }

    override fun visitRegularClass(regularClass: FirRegularClass, data: Any?) {
        withClass(regularClass) {
            resolveSpecificClassLikeSupertypes(regularClass, regularClass.superTypeRefs, resolveRecursively = true)
            visitDeclarationContent(regularClass, null)

            // If the companion object was generated by the compiler, it needs to have it's supertypes resolved just like any other class.
            // This allows additional supertypes to be added by compiler plugins as needed.
            val companionObjectSymbol = regularClass.companionObjectSymbol
            if (companionObjectSymbol?.isCompilerGeneratedCompanion() == true) {
                companionObjectSymbol.fir.accept(this, data)
            }
        }
    }

    override fun visitAnonymousObject(anonymousObject: FirAnonymousObject, data: Any?) {
        withClass(anonymousObject) {
            resolveSpecificClassLikeSupertypes(anonymousObject, anonymousObject.superTypeRefs, resolveRecursively = true)
            visitDeclarationContent(anonymousObject, null)
        }
    }

    @OptIn(PrivateForInline::class)
    inline fun <T> withReplSnippet(replSnippet: FirReplSnippet, body: () -> T): T {
        val original = this.replSnippet
        this.replSnippet = replSnippet
        return try {
            body()
        } finally {
            this.replSnippet = original
        }
    }

    override fun visitReplSnippet(replSnippet: FirReplSnippet, data: Any?) {
        withReplSnippet(replSnippet) {
            visitDeclarationContent(replSnippet, data)
        }
    }

    /**
     * The function won't call supertypeRefs on classLikeDeclaration directly
     */
    fun resolveSpecificClassLikeSupertypes(
        classLikeDeclaration: FirClassLikeDeclaration,
        supertypeRefs: List<FirTypeRef>,
        resolveRecursively: Boolean,
    ): List<FirResolvedTypeRef> {
        return resolveSpecificClassLikeSupertypes(classLikeDeclaration) { transformer, configuration ->
            supertypeRefs.mapTo(mutableListOf()) {
                val superTypeRef = it.transform<FirTypeRef, TypeResolutionConfiguration>(transformer, configuration)
                val coneType = superTypeRef.coneType.unwrapToSimpleTypeUsingLowerBound()
                val typealiasSymbol = coneType.toTypeAliasSymbol(session)
                if (resolveRecursively && typealiasSymbol != null) {
                    // Jump to typealiases in supertypes of class-like types.
                    // We need to make sure that by the time we want to fully expand typealiases in supertypes
                    // we already have analyzed them.
                    visitTypeAlias(typealiasSymbol.fir, null)
                }
                when {
                    coneType is ConeTypeParameterType ->
                        buildErrorTypeRef {
                            source = superTypeRef.source
                            diagnostic = ConeTypeParameterSupertype(coneType.lookupTag.typeParameterSymbol)
                        }
                    coneType is ConeUnionType ->
                        buildErrorTypeRef {
                            source = superTypeRef.source
                            diagnostic = ConeUnionTypeInSupertype
                        }
                    superTypeRef !is FirResolvedTypeRef ->
                        createErrorTypeRef(
                            superTypeRef.source,
                            "Unresolved super-type: ${superTypeRef.render()}",
                            DiagnosticKind.UnresolvedSupertype
                        )
                    else ->
                        superTypeRef
                }
            }.also {
                addSupertypesFromExtensions(classLikeDeclaration, it, transformer, configuration)
                /**
                 * TODO: Supertype resolution for generated classes is not supported in AA (KT-69404)
                 * `resolveRecursively` is set to `true` in the compiler and to `false` in the AA
                 */
                @OptIn(PrivateForInline::class)
                if (resolveRecursively && configuration.useSiteFile != null && classLikeDeclaration is FirRegularClass) {
                    addSupertypesToGeneratedNestedClasses(classLikeDeclaration, transformer, configuration)
                }
            }
        }
    }

    private fun addSupertypesFromExtensions(
        klass: FirClassLikeDeclaration,
        supertypeRefs: MutableList<FirResolvedTypeRef>,
        typeResolveTransformer: FirSpecificTypeResolverTransformer,
        configuration: TypeResolutionConfiguration,
    ) {
        if (supertypeGenerationExtensions.isEmpty()) return
        val typeResolveService = TypeResolveServiceForPlugins(typeResolveTransformer, configuration)
        for (extension in supertypeGenerationExtensions) {
            if (extension.needTransformSupertypes(klass)) {
                extension.computeAdditionalSupertypes(klass, supertypeRefs, typeResolveService as PluginTypeResolver).mapTo(supertypeRefs) {
                    it.toFirResolvedTypeRef(klass.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default))
                }
            }
        }
    }

    private fun addSupertypesToGeneratedNestedClasses(
        klass: FirRegularClass,
        typeResolveTransformer: FirSpecificTypeResolverTransformer,
        configuration: TypeResolutionConfiguration,
    ) {
        if (supertypeGenerationExtensions.isEmpty()) return
        val typeResolveService = TypeResolveServiceForPlugins(typeResolveTransformer, configuration)
        val generatedNestedClasses = klass.generatedNestedClassifiers(session)
        for (nestedClass in generatedNestedClasses) {
            if (nestedClass !is FirRegularClass) continue
            requireWithAttachment(
                nestedClass.superTypeRefs.all { it is FirResolvedTypeRef },
                { "Supertypes of generated class should be resolved"}
            ) {
                val unresolvedTypes = nestedClass.superTypeRefs.filter { it !is FirResolvedTypeRef }
                withEntry("Unresolved types", unresolvedTypes.joinToString(", ") { it.render() })
            }

            @Suppress("UNCHECKED_CAST")
            val superTypes = nestedClass.superTypeRefs.toMutableList() as MutableList<FirResolvedTypeRef>

            var someTypesWereGenerated = false

            for (extension in supertypeGenerationExtensions) {
                if (extension.needTransformSupertypes(nestedClass)) {
                    @OptIn(ExperimentalSupertypesGenerationApi::class)
                    @Suppress("DEPRECATION")
                    val newSupertypes = extension.computeAdditionalSupertypesForGeneratedNestedClass(
                        nestedClass, typeResolveService
                    )
                    if (newSupertypes.isNotEmpty()) {
                        someTypesWereGenerated = true
                        superTypes += newSupertypes.map {
                            it.toFirResolvedTypeRef(klass.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default))
                        }
                    }
                }
            }
            if (someTypesWereGenerated && superTypes.isNotEmpty()) {
                superTypes.removeIf { it.coneType.isAny }
            }
            nestedClass.replaceSuperTypeRefs(superTypes)
        }
    }

    @Suppress("DEPRECATION")
    private class TypeResolveServiceForPlugins(
        val typeResolveTransformer: FirSpecificTypeResolverTransformer,
        val configuration: TypeResolutionConfiguration,
    ) : FirSupertypeGenerationExtension.TypeResolveService() {
        override fun resolveUserType(type: FirUserTypeRef): FirResolvedTypeRef {
            return typeResolveTransformer.withBareTypes(allowed = true) {
                type.transform(typeResolveTransformer, configuration)
            }
        }
    }

    override fun visitTypeAlias(typeAlias: FirTypeAlias, data: Any?) {
        resolveTypeAliasSupertype(typeAlias, typeAlias.expandedTypeRef, resolveRecursively = true)
    }

    fun resolveTypeAliasSupertype(
        typeAlias: FirTypeAlias,
        expandedTypeRef: FirTypeRef,
        resolveRecursively: Boolean,
    ): List<FirResolvedTypeRef> {
        if (expandedTypeRef is FirResolvedTypeRef) {
            return listOf(expandedTypeRef)
        }

        return resolveSpecificClassLikeSupertypes(typeAlias) { transformer, scope ->
            val resolvedTypeRef = transformer.transformTypeRef(expandedTypeRef, scope)

            if (resolveRecursively) {
                fun visitNestedTypeAliases(type: ConeTypeProjection) {
                    val lowerBound = type.type?.lowerBoundIfFlexible() ?: return
                    if (lowerBound is ConeUnionType) {
                        lowerBound.forEachUnionComponentOrSelf(::visitNestedTypeAliases)
                        return
                    }
                    val typeToCheck = lowerBound as? ConeClassLikeType ?: return
                    val symbol = typeToCheck.lookupTag.toSymbol(session)
                    if (symbol is FirTypeAliasSymbol) {
                        visitTypeAlias(symbol.fir, null)
                    } else if (symbol is FirClassLikeSymbol) {
                        for (typeArgument in typeToCheck.typeArguments) {
                            visitNestedTypeAliases(typeArgument)
                        }
                    }
                }

                visitNestedTypeAliases(resolvedTypeRef.coneType)
            }

            listOf(resolvedTypeRef)
        }
    }

    override fun visitFile(file: FirFile, data: Any?) {
        withFile(file) {
            visitDeclarationContent(file, null)
        }
    }

    private inner class SupertypeResolverScopeProvider(
        scopeSession: ScopeSession,
        scopeForLocalClass: PersistentList<FirScope>?,
    ) : FirSupertypeScopeProvider(
        session,
        scopeSession,
        supertypeComputationSession.supertypesSupplier,
        supertypeComputationSession,
        localClassesNavigationInfo,
        scopeForLocalClass,
    ) {
        override fun replSnippet(declaration: FirClassLikeDeclaration): FirReplSnippetSymbol? {
            @OptIn(PrivateForInline::class)
            return replSnippet?.symbol
        }

        override fun resolveAllSupertypesForOuterClass(outerClass: FirClass) {
            return this@FirSupertypeResolverVisitor.resolveAllSupertypesForOuterClass(outerClass)
        }
    }
}

/**
 * Responsible for [creating][prepareOuterScopes] [FirScope]s used to resolve supertypes of a class.
 * These are the same scopes which should be made available when generating declarations within a class,
 * so this abstract class allows sharing some behavior between the resolution transformer and the plugin infrastructure.
 */
internal abstract class FirSupertypeScopeProvider(
    private val session: FirSession,
    private val scopeSession: ScopeSession,
    private val supertypeSupplier: SupertypeSupplier,
    private val supertypeComputationSession: SupertypeComputationSession? = null,
    private val localClassesNavigationInfo: LocalClassesNavigationInfo? = null,
    private val scopeForLocalClass: PersistentList<FirScope>? = null,
) {
    fun prepareOuterScopes(classLikeDeclaration: FirClassLikeDeclaration, forStaticNestedClass: Boolean): PersistentList<FirScope> {
        val classId = classLikeDeclaration.symbol.classId
        val classModuleSession = classLikeDeclaration.moduleData.session

        val result = when {
            classLikeDeclaration.isLocal -> {
                // Typically, local class-like declarations (class, typealias) should be treated specially and supplied with localClassesNavigationInfo.
                // But it seems to be too strict to add an assertion here
                if (localClassesNavigationInfo == null) return persistentListOf()

                val parent = localClassesNavigationInfo.parentForClass[classLikeDeclaration]

                when {
                    parent != null && parent is FirClass -> prepareScopeForNestedClasses(parent, forStaticNestedClass)
                    else -> scopeForLocalClass ?: return persistentListOf()
                }
            }
            (classLikeDeclaration as? FirRegularClass)?.isCompanion == true -> {
                val outerClassFir = classModuleSession.firProvider.getContainingClass(classLikeDeclaration.symbol)?.fir as? FirRegularClass
                prepareScopeForCompanion(outerClassFir ?: return persistentListOf())
            }
            classId.isNestedClass -> {
                val outerClassFir = classModuleSession.firProvider.getContainingClass(classLikeDeclaration.symbol)?.fir as? FirRegularClass
                    ?: return persistentListOf()
                val isStatic = !classLikeDeclaration.isInner
                if (classLikeDeclaration is FirTypeAlias && isStatic && !forStaticNestedClass) {
                    prepareScopeForNestedTypeAliases(outerClassFir)
                } else {
                    prepareScopeForNestedClasses(outerClassFir, isStatic || forStaticNestedClass)
                }
            }
            replSnippet(classLikeDeclaration) != null -> prepareReplScopes(replSnippet(classLikeDeclaration)!!)
            else -> getFirClassifierContainerFileIfAny(classLikeDeclaration.symbol)?.let(::prepareFileScopes) ?: persistentListOf()
        }

        return when {
            forStaticNestedClass -> result
            else -> result.pushingIfNotNull(classLikeDeclaration.typeParametersScope())
        }
    }

    private fun getFirClassifierContainerFileIfAny(symbol: FirClassLikeSymbol<*>): FirFile? {
        return symbol.moduleData.session.firProvider.getFirClassifierContainerFileIfAny(symbol)
    }

    private fun prepareReplScopes(replSnippet: FirReplSnippetSymbol): ScopePersistentList {
        return buildList {
            val symbol = replSnippet.fir.symbol
            val file = symbol.moduleData.session.firProvider.getFirReplSnippetContainerFile(symbol)
            if (file != null) addAll(prepareFileScopes(file))

            // TODO: robuster matching and error reporting on no extension (KT-72969)
            session.replSnippetResolveExtension?.getSnippetScope(replSnippet.fir, session)?.let(::add)
        }.toPersistentList()
    }

    private fun prepareScopeForNestedClasses(klass: FirClass, forStaticNestedClass: Boolean): ScopePersistentList {
        return if (forStaticNestedClass) {
            supertypeComputationSession.getOrPutScopeForStaticNestedClasses(klass) {
                calculateScopes(klass, withCompanionScopes = true, forStaticNestedClass = true)
            }
        } else {
            supertypeComputationSession.getOrPutScopeForNestedClasses(klass) {
                calculateScopes(klass, withCompanionScopes = true, forStaticNestedClass = false)
            }
        }
    }

    private fun prepareScopeForCompanion(klass: FirClass): ScopePersistentList {
        return supertypeComputationSession.getOrPutScopeForCompanion(klass) {
            calculateScopes(klass, withCompanionScopes = false, forStaticNestedClass = true)
        }
    }

    /**
     * Like [prepareScopeForNestedClasses] with `forStaticNestedClass = true`, but the classifiers inherited from the supertypes
     * of [klass] keep their substitution, see [createOtherScopesForNestedClassesOrCompanion].
     */
    private fun prepareScopeForNestedTypeAliases(klass: FirClass): ScopePersistentList {
        return supertypeComputationSession.getOrPutScopeForNestedTypeAliases(klass) {
            calculateScopes(klass, withCompanionScopes = true, forStaticNestedClass = true, forNestedTypeAlias = true)
        }
    }

    private fun prepareFileScopes(file: FirFile): ScopePersistentList {
        return supertypeComputationSession.getOrPutFileScope(file) {
            createImportingScopes(file, session, scopeSession).asReversed().toPersistentList()
        }
    }

    private fun calculateScopes(
        outerClass: FirClass,
        withCompanionScopes: Boolean,
        forStaticNestedClass: Boolean,
        forNestedTypeAlias: Boolean = false,
    ): PersistentList<FirScope> {
        resolveAllSupertypesForOuterClass(outerClass)
        return prepareOuterScopes(outerClass, forStaticNestedClass).pushingAll(
            createOtherScopesForNestedClassesOrCompanion(
                klass = outerClass,
                session = session,
                scopeSession = scopeSession,
                supertypeSupplier = supertypeSupplier,
                withCompanionScopes = withCompanionScopes,
                forStaticNestedClass = forStaticNestedClass,
                forNestedTypeAlias = forNestedTypeAlias,
            )
        )
    }

    protected abstract fun replSnippet(declaration: FirClassLikeDeclaration): FirReplSnippetSymbol?

    /**
     * Resolve all super types. [outerClass] is used as an outer scope for nested class or companion
     */
    protected abstract fun resolveAllSupertypesForOuterClass(outerClass: FirClass)
}

private fun createErrorTypeRef(sourceElement: KtSourceElement?, message: String, kind: DiagnosticKind): FirErrorTypeRef = buildErrorTypeRef {
    source = sourceElement
    diagnostic = ConeSimpleDiagnostic(message, kind)
}

open class SupertypeComputationSession {
    private val fileScopesMap = hashMapOf<FirFile, ScopePersistentList>()
    private val scopesForNestedClassesMap = hashMapOf<FirClass, ScopePersistentList>()
    private val scopesForStaticNestedClassesMap = hashMapOf<FirClass, ScopePersistentList>()
    private val scopesForNestedTypeAliasesMap = hashMapOf<FirClass, ScopePersistentList>()
    private val scopesForCompanionMap = hashMapOf<FirClass, ScopePersistentList>()
    private val supertypeStatusMap = linkedMapOf<FirClassLikeDeclaration, SupertypeComputationStatus>()

    val supertypesSupplier: SupertypeSupplier = object : SupertypeSupplier() {
        override fun forClass(firClass: FirClass, useSiteSession: FirSession): List<ConeClassLikeType> {
            val typeRefsFromSession = (getSupertypesComputationStatus(firClass) as? SupertypeComputationStatus.Computed)?.supertypeRefs
            val typeRefsToReturn = typeRefsFromSession ?: getResolvedSuperTypeRefsForOutOfSessionDeclaration(firClass, useSiteSession)
            return typeRefsToReturn.mapNotNull { it.coneTypeSafe<ConeClassLikeType>() }
        }

        override fun expansionForTypeAlias(typeAlias: FirTypeAlias, useSiteSession: FirSession): ConeSimpleKotlinType? {
            if (typeAlias.expandedTypeRef is FirResolvedTypeRef) {
                return typeAlias.expandedConeType
            }

            val typeRefsFromSession = (getSupertypesComputationStatus(typeAlias) as? SupertypeComputationStatus.Computed)?.supertypeRefs
            val typeRefsToReturn = (typeRefsFromSession ?: getResolvedSuperTypeRefsForOutOfSessionDeclaration(typeAlias, useSiteSession))
            return typeRefsToReturn.firstOrNull()?.coneTypeSafe<ConeKotlinType>()?.asTypeAliasExpansionOrNull()
        }
    }

    fun getSupertypesComputationStatus(classLikeDeclaration: FirClassLikeDeclaration): SupertypeComputationStatus =
        supertypeStatusMap[classLikeDeclaration] ?: NotComputed

    fun getOrPutFileScope(file: FirFile, scope: () -> ScopePersistentList): ScopePersistentList =
        fileScopesMap.getOrPut(file) { scope() }

    fun getOrPutScopeForNestedClasses(klass: FirClass, scope: () -> ScopePersistentList): ScopePersistentList =
        scopesForNestedClassesMap.getOrPut(klass) { scope() }

    fun getOrPutScopeForStaticNestedClasses(klass: FirClass, scope: () -> ScopePersistentList): ScopePersistentList =
        scopesForStaticNestedClassesMap.getOrPut(klass) { scope() }

    fun getOrPutScopeForNestedTypeAliases(klass: FirClass, scope: () -> ScopePersistentList): ScopePersistentList =
        scopesForNestedTypeAliasesMap.getOrPut(klass) { scope() }

    fun getOrPutScopeForCompanion(klass: FirClass, scope: () -> ScopePersistentList): ScopePersistentList =
        scopesForCompanionMap.getOrPut(klass) { scope() }

    fun startComputingSupertypes(classLikeDeclaration: FirClassLikeDeclaration) {
        require(supertypeStatusMap[classLikeDeclaration] == null) {
            "Unexpected in startComputingSupertypes supertype status for $classLikeDeclaration: ${supertypeStatusMap[classLikeDeclaration]}"
        }

        supertypeStatusMap[classLikeDeclaration] = SupertypeComputationStatus.Computing
    }

    fun storeSupertypes(classLikeDeclaration: FirClassLikeDeclaration, resolvedTypesRefs: List<FirResolvedTypeRef>) {
        require(supertypeStatusMap[classLikeDeclaration] is Computing) {
            "Unexpected in storeSupertypes supertype status for $classLikeDeclaration: ${supertypeStatusMap[classLikeDeclaration]}"
        }

        supertypeStatusMap[classLikeDeclaration] = SupertypeComputationStatus.Computed(resolvedTypesRefs)
        newClassifiersForBreakingLoops.add(classLikeDeclaration)
    }

    private val newClassifiersForBreakingLoops = mutableListOf<FirClassLikeDeclaration>()

    /**
     * @param supertypeRefs a collection where at least one element is [FirErrorTypeRef] for looped references
     */
    protected open fun updateSuperType(classLikeDeclaration: FirClassLikeDeclaration, supertypeRefs: List<FirResolvedTypeRef>) {
        supertypeStatusMap[classLikeDeclaration] = SupertypeComputationStatus.Computed(supertypeRefs)
    }

    protected open fun getResolvedSuperTypeRefsForOutOfSessionDeclaration(
        classLikeDeclaration: FirClassLikeDeclaration,
        useSiteSession: FirSession,
    ): List<FirResolvedTypeRef> = when (classLikeDeclaration) {
        is FirClass -> classLikeDeclaration.superTypeRefs.filterIsInstance<FirResolvedTypeRef>()
        is FirTypeAlias -> listOfNotNull(classLikeDeclaration.expandedTypeRef as? FirResolvedTypeRef)
    }

    /**
     * This method is used only to resolve the super type hierarchy. It may return an empty list if the hierarchy is fully resolved.
     */
    open fun supertypeRefs(declaration: FirClassLikeDeclaration, useSiteSession: FirSession): List<FirTypeRef> = when (declaration) {
        is FirRegularClass -> declaration.superTypeRefs
        is FirTypeAlias -> listOf(declaration.expandedTypeRef)
        else -> emptyList()
    }

    /**
     * The main purpose of this function is to find and report loops in supertypes for combined class / typealias hierarchy.
     *
     * In principle, we solve here a classic task of finding loops in an oriented graph, with some specifics:
     *
     * - there are two types of vertices: classes and typealiases
     * - there are two types of edges: "solid" describes subtyping or typealias main classifier, "dotted" describes type arguments
     * - an oriented loop consisting of "solid" edges only is important for us anyway
     * - an oriented loop including "dotted" edges is important for us if all vertices are typealiases
     *
     * You can find some green examples in testData/diagnostics/tests/cyclicHierarchy/withTypeAlias0.kt.
     * You can find some red examples in testData/diagnostics/tests/cyclicHierarchy/withTypeAlias.kt, withTypeAlias2.kt.
     *
     * @param declaration declaration to be checked for loops
     * @param visited visited declarations during the current loop search (DFS tree)
     * @param looped declarations inside loop
     * @param pathOrderedSet declaration ordered set (in visit order) on a current path (DFS branch).
     * @param localClassesNavigationInfo auxiliary parameter to find local classes parents
     *
     * The parameters [visited], [looped], [pathOrderedSet] exist
     * to avoid repeated memory allocation for each search, see `LLFirSupertypeComputationSession`.
     */
    protected fun breakLoopFor(
        declaration: FirClassLikeDeclaration,
        session: FirSession,
        visited: MutableSet<FirClassLikeDeclaration>, // always empty for LL FIR
        looped: MutableSet<FirClassLikeDeclaration>, // always empty for LL FIR
        pathOrderedSet: LinkedHashSet<FirClassLikeDeclaration>,
        localClassesNavigationInfo: LocalClassesNavigationInfo?,
        supertypeResolver: FirSupertypeResolverVisitor,
    ) {
        require(pathOrderedSet.isEmpty()) { "Path ordered set should be empty before starting" }

        /**
         * Local function that operates as a DFS node during loop search.
         *
         * @param classLikeDeclaration DFS node declaration, if any
         * @param wasSubtypingInvolved loop contains at least one class
         * @param wereTypeArgumentsInvolved loop contains at least one "dotted" edge
         */
        fun checkIsInLoop(
            classLikeDeclaration: FirClassLikeDeclaration?,
            wasSubtypingInvolved: Boolean,
            wereTypeArgumentsInvolved: Boolean,
        ) {
            if (classLikeDeclaration == null) return
            require(!wasSubtypingInvolved || !wereTypeArgumentsInvolved) {
                "This must hold by induction, because otherwise such a loop is allowed"
            }

            val supertypeStatus = supertypeStatusMap[classLikeDeclaration]
            val supertypeRefs: List<FirResolvedTypeRef> = if (supertypeStatus != null) {
                require(supertypeStatus is Computed) {
                    "Expected computed supertypes in breakLoops for ${classLikeDeclaration.symbol.classId}"
                }

                supertypeStatus.supertypeRefs
            } else {
                getResolvedSuperTypeRefsForOutOfSessionDeclaration(classLikeDeclaration, session)
            }

            if (classLikeDeclaration in visited) {
                if (classLikeDeclaration in pathOrderedSet) {
                    looped.add(classLikeDeclaration)
                    looped.addAll(pathOrderedSet.reversed().takeWhile { element -> element != classLikeDeclaration })
                }

                return
            }

            val declarationIsAdded = pathOrderedSet.add(classLikeDeclaration)
            require(declarationIsAdded) { "The considered declaration should be unique" }
            visited.add(classLikeDeclaration)

            val classId = classLikeDeclaration.classId
            if (classId.isNestedClass) {
                val parentFir = when {
                    !classLikeDeclaration.isLocal -> session.firProvider.getContainingClass(classLikeDeclaration.symbol)?.fir
                    localClassesNavigationInfo != null -> localClassesNavigationInfo.parentForClass[classLikeDeclaration]
                    else -> error("Couldn't retrieve the parent of a local class because there's no `LocalClassesNavigationInfo`")
                }
                if (parentFir is FirClassLikeDeclaration) {
                    checkIsInLoop(parentFir, wasSubtypingInvolved, wereTypeArgumentsInvolved)
                }
            }

            val isTypeAlias = classLikeDeclaration is FirTypeAlias
            val isSubtypingCurrentlyInvolved = !isTypeAlias

            // This is an optimization that prevents collecting
            // loops we don't want to report anyway.
            if (wereTypeArgumentsInvolved && isSubtypingCurrentlyInvolved) {
                pathOrderedSet.remove(classLikeDeclaration)
                // This declaration can be visited once more, for example, to find loops beginning with it
                visited.remove(classLikeDeclaration)
                return
            }

            val isSubtypingInvolved = wasSubtypingInvolved || isSubtypingCurrentlyInvolved
            var superTypeNeedsUpdate = false
            val resultSupertypeRefs = mutableListOf<FirResolvedTypeRef>()
            for ((index, supertypeRef = value) in supertypeRefs.withIndex()) {
                if (isTypeAlias) {
                    // For case like typealias S = @S SomeAnnotation
                    for (annotation in supertypeRef.annotations) {
                        val resolvedType = annotation.resolvedType as? ConeClassLikeType ?: continue
                        val annotationClassLikeDeclaration = resolvedType.lookupTag.toSymbol(session)?.fir
                        checkIsInLoop(annotationClassLikeDeclaration, wasSubtypingInvolved, wereTypeArgumentsInvolved)
                    }
                }

                // A type alias may expand to a union type, and each of its components is a separate edge
                supertypeRef.coneType.forEachUnionComponentOrSelf { supertypeComponent ->
                    val componentType =
                        supertypeComponent.lowerBoundIfFlexible() as? ConeClassLikeType ?: return@forEachUnionComponentOrSelf
                    // rhs value is required only for the Analysis API, as in the CLI mode there are no invisible dependencies
                    val supertypeFir = componentType.lookupTag.toSymbol(session)?.fir
                        ?: componentType.lookupTag.toSymbol(classLikeDeclaration.moduleData.session)?.fir
                    checkIsInLoop(supertypeFir, isSubtypingInvolved, wereTypeArgumentsInvolved)
                }

                // This is an optimization that prevents collecting
                // loops we don't want to report anyway.
                if (!isSubtypingInvolved) {
                    val areTypeArgumentsCurrentlyInvolved = true

                    fun checkTypeArgumentsRecursively(type: ConeKotlinType, visitedTypes: MutableSet<ConeKotlinType>) {
                        if (type in visitedTypes) return
                        visitedTypes += type
                        for (typeArgument in type.typeArguments) {
                            typeArgument.type?.lowerBoundIfFlexible()?.forEachUnionComponentOrSelf {
                                val typeToCheck = it.lowerBoundIfFlexible() as? ConeClassLikeType ?: return@forEachUnionComponentOrSelf
                                checkIsInLoop(
                                    typeToCheck.lookupTag.toSymbol(session)?.fir,
                                    wasSubtypingInvolved, areTypeArgumentsCurrentlyInvolved,
                                )
                                checkTypeArgumentsRecursively(typeToCheck, visitedTypes)
                            }
                        }
                    }

                    supertypeRef.coneType.forEachUnionComponentOrSelf {
                        checkTypeArgumentsRecursively(it, mutableSetOf())
                    }
                }

                resultSupertypeRefs.add(
                    if (classLikeDeclaration in looped && supertypeRef !is FirImplicitBuiltinTypeRef) {
                        superTypeNeedsUpdate = true
                        createErrorTypeRef(
                            supertypeRef.source,
                            // A loop may have been caused by the outer declaration, not necessarily `supertypeRef`
                            "Loop in supertypes involving ${classLikeDeclaration.symbol.classId}",
                            if (isTypeAlias) DiagnosticKind.RecursiveTypealiasExpansion else DiagnosticKind.LoopInSupertype
                        )
                    } else if (supertypeRef.coneType.contains { it is ConeUnionType }) {
                        // During the first resolution round, referenced type aliases might not have been resolved yet,
                        // so unions like `A | B` were optimistically resolved as `Nothing | A | B`.
                        // Now, `A` is expandable, and we know if it's actually bounded by `RichError` so we can rerun type resolution.
                        val originalTypeRef = when (classLikeDeclaration) {
                            is FirTypeAlias -> classLikeDeclaration.expandedTypeRef
                            is FirClass -> classLikeDeclaration.superTypeRefs[index]
                        }
                        if (originalTypeRef !is FirResolvedTypeRef) {
                            superTypeNeedsUpdate = true
                            supertypeResolver.useSpecificTypeResolverOn(
                                classLikeDeclaration,
                                expandUnionComponents = true
                            ) { transformer, configuration ->
                                // The first round resolved nested type refs like the arguments in `List<String | TA>` in place, and other
                                // nodes may share them, like explicit constructor calls, so they are re-resolved in place
                                originalTypeRef.transformChildren(FirReResolveTypeRefsTransformer(transformer), configuration)
                                transformer.transformTypeRef(originalTypeRef, configuration)
                            }
                        } else {
                            supertypeRef
                        }

                    } else {
                        supertypeRef
                    }
                )
            }

            if (superTypeNeedsUpdate) {
                updateSuperType(classLikeDeclaration, resultSupertypeRefs)
            }

            pathOrderedSet.remove(classLikeDeclaration)
        }

        checkIsInLoop(declaration, wasSubtypingInvolved = false, wereTypeArgumentsInvolved = false)
        require(pathOrderedSet.isEmpty()) { "Path ordered set should be empty after finishing" }
    }

    fun breakLoops(
        session: FirSession,
        localClassesNavigationInfo: LocalClassesNavigationInfo?,
        supertypeResolverVisitor: FirSupertypeResolverVisitor
    ) {
        val visitedClassLikeDecls = mutableSetOf<FirClassLikeDeclaration>()
        val loopedClassLikeDecls = mutableSetOf<FirClassLikeDeclaration>()
        val pathOrderedSet = LinkedHashSet<FirClassLikeDeclaration>()

        for (classifier in newClassifiersForBreakingLoops) {
            breakLoopFor(
                declaration = classifier,
                session = session,
                visited = visitedClassLikeDecls,
                looped = loopedClassLikeDecls,
                pathOrderedSet = pathOrderedSet,
                localClassesNavigationInfo = localClassesNavigationInfo,
                supertypeResolver = supertypeResolverVisitor,
            )
        }

        newClassifiersForBreakingLoops.clear()
    }

    fun getResolvedSupertypeRefs(classLikeDeclaration: FirClassLikeDeclaration): List<FirResolvedTypeRef> {
        val status = getSupertypesComputationStatus(classLikeDeclaration)
        require(status is Computed) {
            "Unexpected status at FirApplySupertypesTransformer: $status for ${classLikeDeclaration.symbol.classId}"
        }
        return status.supertypeRefs
    }

    fun getResolvedExpandedTypeRef(typeAlias: FirTypeAlias): FirTypeRef {
        val supertypeRefs = getResolvedSupertypeRefs(typeAlias)
        assert(supertypeRefs.size == 1) {
            "Expected single supertypeRefs, but found ${supertypeRefs.size} in ${typeAlias.symbol.classId}"
        }
        return supertypeRefs[0]
    }

    fun expandTypealiasInPlace(typeRef: FirTypeRef, session: FirSession, isClassSupertype: Boolean): FirTypeRef {
        return when (typeRef) {
            is FirImplicitBuiltinTypeRef, is FirErrorTypeRef -> typeRef
            else -> {
                val expanded = typeRef.coneType.fullyExpandedType(session, ::getResolvedExpandedType)
                when {
                    expanded == typeRef.coneType -> typeRef
                    // An explicitly written union type is reported during type resolution, see `resolveSpecificClassLikeSupertypes`,
                    // but a type alias to a union type is only discovered after expansion.
                    isClassSupertype && expanded is ConeUnionType -> buildErrorTypeRef {
                        source = typeRef.source
                        diagnostic = ConeUnionTypeInSupertype
                    }
                    session.languageVersionSettings.getFlag(AnalysisFlags.expandTypeAliasesInTypeResolution) ->
                        typeRef.withReplacedConeType(expanded)
                    else -> typeRef
                }
            }
        }
    }

    private fun getResolvedExpandedType(typeAlias: FirTypeAlias): ConeSimpleKotlinType? =
        (typeAlias.expandedTypeRef.takeIf { it is FirResolvedTypeRef }
            ?: getResolvedExpandedTypeRef(typeAlias)).coneType.asTypeAliasExpansionOrNull()
}

fun SupertypeComputationSession?.getOrPutFileScope(
    file: FirFile,
    scope: () -> ScopePersistentList,
): ScopePersistentList = this?.getOrPutFileScope(file, scope) ?: scope()

fun SupertypeComputationSession?.getOrPutScopeForNestedClasses(
    klass: FirClass,
    scope: () -> ScopePersistentList,
): ScopePersistentList = this?.getOrPutScopeForNestedClasses(klass, scope) ?: scope()

fun SupertypeComputationSession?.getOrPutScopeForStaticNestedClasses(
    klass: FirClass,
    scope: () -> ScopePersistentList,
): ScopePersistentList = this?.getOrPutScopeForStaticNestedClasses(klass, scope) ?: scope()

fun SupertypeComputationSession?.getOrPutScopeForNestedTypeAliases(
    klass: FirClass,
    scope: () -> ScopePersistentList,
): ScopePersistentList = this?.getOrPutScopeForNestedTypeAliases(klass, scope) ?: scope()

fun SupertypeComputationSession?.getOrPutScopeForCompanion(
    klass: FirClass,
    scope: () -> ScopePersistentList,
): ScopePersistentList = this?.getOrPutScopeForCompanion(klass, scope) ?: scope()

sealed class SupertypeComputationStatus {
    object NotComputed : SupertypeComputationStatus()
    object Computing : SupertypeComputationStatus()

    class Computed(val supertypeRefs: List<FirResolvedTypeRef>) : SupertypeComputationStatus()
}

private typealias ScopePersistentList = PersistentList<FirScope>

private fun <E> PersistentList<E>.pushing(element: E): PersistentList<E> = addingAt(0, element)
private fun <E> PersistentList<E>.pushingAll(collection: Collection<E>): PersistentList<E> = addingAllAt(0, collection)

private fun ScopePersistentList.pushingIfNotNull(scope: FirScope?): ScopePersistentList = if (scope == null) this else pushing(scope)
