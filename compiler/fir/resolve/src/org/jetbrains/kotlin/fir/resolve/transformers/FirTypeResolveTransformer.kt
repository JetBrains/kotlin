/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget.*
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.diagnostics.ConeCannotResolveEqualityBoundType
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.FirAnnotationCall
import org.jetbrains.kotlin.fir.expressions.builder.buildAnnotationCallCopy
import org.jetbrains.kotlin.fir.expressions.builder.buildAnnotationCopy
import org.jetbrains.kotlin.fir.expressions.builder.buildExpressionStub
import org.jetbrains.kotlin.fir.extensions.replSnippetResolveExtension
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.TypeResolutionConfiguration
import org.jetbrains.kotlin.fir.resolve.typeResolver
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeAmbiguouslyResolvedAnnotationFromPlugin
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeCyclicTypeBound
import org.jetbrains.kotlin.fir.resolve.lookupSuperTypes
import org.jetbrains.kotlin.fir.resolve.symbol
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.createImportingScopes
import org.jetbrains.kotlin.fir.scopes.getNestedClassifierScope
import org.jetbrains.kotlin.fir.scopes.impl.FirMemberTypeParameterScope
import org.jetbrains.kotlin.fir.scopes.impl.nestedClassifierScope
import org.jetbrains.kotlin.fir.scopes.impl.wrapNestedClassifierScopeWithSubstitutionForSuperType
import org.jetbrains.kotlin.fir.scopes.impl.wrapNestedClassifierScopeWithoutSubstitution
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.visitors.transformSingle
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.DFS
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

class FirTypeResolveProcessor(
    session: FirSession,
    scopeSession: ScopeSession
) : FirTransformerBasedResolveProcessor(session, scopeSession, FirResolvePhase.TYPES) {
    override val transformer: FirTypeResolveTransformer = FirTypeResolveTransformer(session, scopeSession)
}

fun <F : FirClassLikeDeclaration> F.runTypeResolvePhaseForLocalClass(
    session: FirSession,
    scopeSession: ScopeSession,
    currentScopeList: List<FirScope>,
    useSiteFile: FirFile,
    containingDeclarations: List<FirDeclaration>,
): F {
    val transformer = FirTypeResolveTransformer(
        session,
        scopeSession,
        currentScopeList,
        initialCurrentFile = useSiteFile,
        classDeclarationsStack = containingDeclarations.filterIsInstanceTo(ArrayDeque()),
    )

    return this.transform(transformer, null)
}

@OptIn(PrivateForInline::class)
open class FirTypeResolveTransformer(
    final override val session: FirSession,
    @property:PrivateForInline val scopeSession: ScopeSession,
    initialScopes: List<FirScope> = emptyList(),
    initialCurrentFile: FirFile? = null,
    @property:PrivateForInline val classDeclarationsStack: ArrayDeque<FirClass> = ArrayDeque(),
) : FirAbstractTreeTransformer<Any?>(FirResolvePhase.TYPES) {
    /**
     * All current scopes sorted from outermost to innermost.
     */
    @PrivateForInline
    var scopes: PersistentList<FirScope> = initialScopes.asReversed().toPersistentList()

    /**
     * Scopes that are accessible statically, i.e. [scopes] minus type parameter scopes.
     */
    @PrivateForInline
    var staticScopes: PersistentList<FirScope> = scopes

    @set:PrivateForInline
    var scopesBefore: PersistentList<FirScope>? = null

    @set:PrivateForInline
    var staticScopesBefore: PersistentList<FirScope>? = null

    private inline fun <T> withStaticScopes(value: Boolean, crossinline action: () -> T): T {
        return withScopeCleanup {
            if (value) scopes = staticScopes
            action()
        }
    }

    private val typeResolverTransformer: FirSpecificTypeResolverTransformer = FirSpecificTypeResolverTransformer(session, expandTypeAliases = true)

    @PrivateForInline
    var currentFile: FirFile? = initialCurrentFile

    override fun transformFile(file: FirFile, data: Any?): FirFile {
        checkSessionConsistency(file)
        return withFileScope(file) {
            super.transformFile(file, data)
        }
    }

    inline fun <R> withFileScope(file: FirFile, crossinline action: () -> R): R {
        currentFile = file
        return withScopeCleanup {
            addScopes(createImportingScopes(file, session, scopeSession))
            action()
        }
    }

    override fun transformReplSnippet(replSnippet: FirReplSnippet, data: Any?): FirReplSnippet {
        whileAnalysing(session, replSnippet) {
            return withReplSnippetScope(replSnippet) {
                transformElement(replSnippet, data)
            }
        }
    }

    inline fun <R> withReplSnippetScope(replSnippet: FirReplSnippet, crossinline action: () -> R): R {
        return withScopeCleanup {
            // TODO: robuster matching and error reporting on no extension (KT-72969)
            session.replSnippetResolveExtension?.getSnippetScope(replSnippet, session)?.let {
                addScopes(listOf(it))
            }

            action()
        }
    }

    override fun transformRegularClass(regularClass: FirRegularClass, data: Any?): FirStatement {
        whileAnalysing(session, regularClass) {
            withClassDeclarationCleanup(regularClass) {
                transformClassTypeParameters(regularClass, data)
                return resolveClassContent(regularClass, data)
            }
        }
    }

    fun transformClassTypeParameters(firClass: FirClass, data: Any?) {
        withScopeCleanup {
            // Remove type parameter scopes for classes that are neither inner nor local
            if (removeOuterTypeParameterScope(firClass)) {
                this.scopes = staticScopes
            }
            addTypeParametersScope(firClass)

            resolveTypeParameterBounds(firClass)
            unboundCyclesInTypeParametersSupertypes(firClass)
        }
    }

    inline fun <R> withClassDeclarationCleanup(regularClass: FirRegularClass, action: () -> R): R {
        return withClassDeclarationCleanup(classDeclarationsStack, regularClass, action)
    }

    override fun transformAnonymousObject(anonymousObject: FirAnonymousObject, data: Any?): FirStatement {
        withClassDeclarationCleanup(classDeclarationsStack, anonymousObject) {
            // Anonymous objects can declare type parameters only in red code, they are visible in their own bounds only
            transformClassTypeParameters(anonymousObject, data)
            return resolveClassContent(anonymousObject, data)
        }
    }

    override fun transformConstructor(constructor: FirConstructor, data: Any?): FirConstructor = whileAnalysing(session, constructor) {
        return withScopeCleanup {
            addTypeParametersScope(constructor)
            val result = transformDeclaration(constructor, data) as FirConstructor

            if (result.isPrimary) {
                val shouldAddDefaultStubs = session.languageVersionSettings.getFlag(AnalysisFlags.stdlibCompilation) &&
                        session.moduleData.isCommon &&
                        constructor.returnTypeRef.coneType.classId == StandardClassIds.Enum
                for (valueParameter in result.valueParameters) {
                    if (valueParameter.correspondingProperty != null) {
                        valueParameter.moveOrDeleteIrrelevantAnnotations()
                    }
                    if (shouldAddDefaultStubs) {
                        valueParameter.replaceDefaultValue(buildExpressionStub()) // TODO: Remove when KT-67381 is implemented
                    }
                }
            }

            result
        }
    }

    override fun transformAnonymousInitializer(anonymousInitializer: FirAnonymousInitializer, data: Any?): FirAnonymousInitializer {
        return withScopeCleanup {
            transformDeclaration(anonymousInitializer, data) as FirAnonymousInitializer
        }
    }

    override fun transformErrorPrimaryConstructor(errorPrimaryConstructor: FirErrorPrimaryConstructor, data: Any?): FirConstructor =
        transformConstructor(errorPrimaryConstructor, data)

    override fun transformTypeAlias(typeAlias: FirTypeAlias, data: Any?): FirTypeAlias = whileAnalysing(session, typeAlias) {
        withScopeCleanup {
            addTypeParametersScope(typeAlias)
            transformDeclaration(typeAlias, data)
        } as FirTypeAlias
    }

    override fun transformEnumEntry(enumEntry: FirEnumEntry, data: Any?): FirEnumEntry = whileAnalysing(session, enumEntry) {
        enumEntry.transformReturnTypeRef(this, data)
        enumEntry.transformTypeParameters(this, data)
        enumEntry.transformAnnotations(this, data)
        enumEntry
    }

    override fun transformReceiverParameter(receiverParameter: FirReceiverParameter, data: Any?): FirReceiverParameter {
        val transformedAnnotations = receiverParameter.transformAnnotations(this, data)
        return typeResolverTransformer.withBareTypes(receiverParameter.containingDeclarationSymbol.let { it is FirCallableSymbol && it.isCompanionExtension }) {
            transformedAnnotations.transformTypeRef(this, data)
        }
    }

    override fun transformProperty(property: FirProperty, data: Any?): FirProperty = whileAnalysing(session, property) {
        withStaticScopes(property.isCompanionBlockMember) {
            addTypeParametersScope(property)
            resolveTypeParameterBounds(property)
            property
                .transformReturnTypeRef(this, data)
                .transformReceiverParameter(this, data)
                .transformContextParameters(this, data)
                .transformGetter(this, data)
                .transformSetter(this, data)
                .transformBackingField(this, data)
                .transformAnnotations(this, data)

            if (property.isFromVararg == true) {
                property.transformTypeToArrayType(session)
                property.backingField?.transformTypeToArrayType(session)
                setAccessorTypesByPropertyType(property)
            }

            when {
                property.returnTypeRef is FirResolvedTypeRef && property.delegate != null -> {
                    setAccessorTypesByPropertyType(property)
                }
                property.returnTypeRef !is FirResolvedTypeRef && property.initializer == null &&
                        property.getter?.returnTypeRef is FirResolvedTypeRef -> {
                    val returnTypeRef = property.getter!!.returnTypeRef

                    property.replaceReturnTypeRef(returnTypeRef.copyWithNewSourceKind(KtFakeSourceElementKind.PropertyTypeFromGetterReturnType))
                    property.backingField?.replaceReturnTypeRef(
                        returnTypeRef.copyWithNewSourceKind(KtFakeSourceElementKind.PropertyTypeFromGetterReturnType)
                    )

                    property.setter?.valueParameters?.forEach {
                        it.replaceReturnTypeRef(
                            returnTypeRef.copyWithNewSourceKind(KtFakeSourceElementKind.PropertyTypeFromGetterReturnType)
                        )
                    }
                }
            }

            unboundCyclesInTypeParametersSupertypes(property)

            property.moveOrDeleteIrrelevantAnnotations()
            property
        }
    }

    private fun setAccessorTypesByPropertyType(property: FirProperty) {
        property.getter?.replaceReturnTypeRef(property.returnTypeRef)
        property.setter?.valueParameters?.forEach { it.replaceReturnTypeRef(property.returnTypeRef) }
    }

    override fun transformField(field: FirField, data: Any?): FirField = whileAnalysing(session, field) {
        withScopeCleanup {
            field.transformReturnTypeRef(this, data).transformAnnotations(this, data)
            field
        }
    }

    override fun transformBackingField(backingField: FirBackingField, data: Any?): FirStatement = whileAnalysing(session, backingField) {
        backingField.transformAnnotations(this, data)
        super.transformBackingField(backingField, data)
    }

    override fun transformNamedFunction(
        namedFunction: FirNamedFunction,
        data: Any?,
    ): FirNamedFunction = whileAnalysing(session, namedFunction) {
        withStaticScopes(namedFunction.isCompanionBlockMember) {
            addTypeParametersScope(namedFunction)

            resolveTypeParameterBounds(namedFunction)

            namedFunction
                .transformReturnTypeRef(this, data)
                .transformReceiverParameter(this, data)
                .transformContextParameters(this, data)
                .transformValueParameters(this, data)
                .transformBody(this, data)
                .transformAnnotations(this, data)
                .also {
                    unboundCyclesInTypeParametersSupertypes(it as FirTypeParametersOwner)
                }

            if (namedFunction.source?.kind == KtFakeSourceElementKind.DataClassGeneratedMembers.CopyFunction &&
                namedFunction.name == StandardNames.DATA_CLASS_COPY
            ) {
                for (valueParameter in namedFunction.valueParameters) {
                    valueParameter.moveOrDeleteIrrelevantAnnotations()
                }
            }

            namedFunction
        }
    }

    private fun <T> resolveTypeParameterBounds(declaration: T) where T : FirTypeParameterRefsOwner, T : FirDeclaration {
        if (declaration.typeParameters.isEmpty()) return

        // Type parameter bounds can contain union types which can depend on other type parameters.
        // When resolving these union types, we have to inspect the dependency's bounds which might not be resolved yet.
        // Example: T : List<F | Foo>, F : Value
        // As a solution, we resolve the bounds once where we can encounter unresolved bounds in the "bounded by error type" check.
        // Then we sort the type parameters topologically (reversed) and resolve them again. This time, unresolved bounds can only be
        // encountered in illegal loops like `T : T | RichError`.

        declaration.transformTypeParameters(this, null)

        val sorted = DFS.topologicalOrder(
            declaration.typeParameters.filterIsInstance<FirTypeParameter>()
        ) { typeParameter ->
            buildList {
                typeParameter.bounds.forEach { bound ->
                    bound.coneType.forEachType { type ->
                        if (type is ConeTypeParameterType) {
                            val symbol = type.lookupTag.symbol
                            if (symbol.containingDeclarationSymbol == declaration.symbol) {
                                add(symbol.fir)
                            }
                        }
                    }
                }
            }
        }.asReversed()

        for (typeParameter in sorted) {
            typeParameter.transformBounds(FirUnresolveTypeRefsTransformer, null)
            typeParameter.transformBounds(this, null)
        }
    }

    private fun unboundCyclesInTypeParametersSupertypes(typeParametersOwner: FirTypeParameterRefsOwner) {
        for (typeParameter in typeParametersOwner.typeParameters) {
            if (typeParameter !is FirTypeParameter) continue
            if (hasSupertypePathToParameter(typeParameter, typeParameter, mutableSetOf())) {
                val errorType = buildErrorTypeRef {
                    diagnostic = ConeCyclicTypeBound(typeParameter.symbol, typeParameter.bounds.toImmutableList())
                    source = typeParameter.bounds.first().source
                }
                typeParameter.replaceBounds(
                    listOf(errorType)
                )
            }
        }
    }

    private fun hasSupertypePathToParameter(
        currentTypeParameter: FirTypeParameter,
        typeParameter: FirTypeParameter,
        visited: MutableSet<FirTypeParameter>
    ): Boolean {
        if (visited.isNotEmpty() && currentTypeParameter == typeParameter) return true
        if (!visited.add(currentTypeParameter)) return false

        fun ConeKotlinType.nextTypeParameters(): List<FirTypeParameter> = when (this) {
            is ConeTypeParameterType -> [lookupTag.typeParameterSymbol.fir]
            is ConeDefinitelyNotNullType -> original.nextTypeParameters()
            is ConeUnionType -> buildList {
                addAll(primaryType.nextTypeParameters())
                richErrorTypes.flatMapTo(this) { it.nextTypeParameters() }
            }
            is ConeFlexibleType, is ConeCapturedType, is ConeIntersectionType, is ConeClassLikeType,
            is ConeIntegerLiteralType, is ConeStubType, is ConeTypeVariableType,
                -> emptyList()
        }

        return currentTypeParameter.bounds.any { bound ->
            val nextTypeParameters = bound.coneTypeOrNull?.nextTypeParameters() ?: return@any false

            nextTypeParameters.any {
                hasSupertypePathToParameter(it, typeParameter, visited)
            }
        }
    }

    override fun transformImplicitTypeRef(implicitTypeRef: FirImplicitTypeRef, data: Any?): FirTypeRef {
        return implicitTypeRef
    }

    override fun transformTypeRef(typeRef: FirTypeRef, data: Any?): FirResolvedTypeRef {
        return typeRef.transform(
            typeResolverTransformer,
            TypeResolutionConfiguration(
                scopes.asReversed(),
                classDeclarationsStack,
                currentFile
            )
        )
    }

    private fun FirValueParameter.setEqualityBoundType() {
        val equalityBoundAnnotation = annotations.getAnnotationByClassId(StandardClassIds.Annotations.EqualityBound, session) ?: return
        val boundArgument = equalityBoundAnnotation.findArgumentByName(StandardClassIds.Annotations.ParameterNames.equalityBound)
        val resolvedType = (boundArgument as? FirGetClassCall)?.argument?.let { getClassLhs ->
            val configuration = TypeResolutionConfiguration(
                scopes.asReversed(),
                classDeclarationsStack,
                currentFile
            )
            session.typeResolver.resolveEqualityBoundTypeOrNull(getClassLhs, configuration)
        }
        equalityBoundType = resolvedType ?: ConeErrorType(ConeCannotResolveEqualityBoundType)
    }

    override fun transformValueParameter(
        valueParameter: FirValueParameter,
        data: Any?,
    ): FirStatement = whileAnalysing(session, valueParameter) {
        valueParameter.transformReturnTypeRef(this, data)
        if (LanguageFeature.StrictEquals.isEnabled()) {
            valueParameter.setEqualityBoundType()
        }
        valueParameter.transformAnnotations(this, data)
        valueParameter.transformVarargTypeToArrayType(session)
        valueParameter
    }

    override fun transformBlock(block: FirBlock, data: Any?): FirStatement {
        return block
    }

    override fun transformArgumentList(argumentList: FirArgumentList, data: Any?): FirArgumentList {
        return argumentList
    }

    override fun transformAnnotation(annotation: FirAnnotation, data: Any?): FirStatement {
        shouldNotBeCalled()
    }

    override fun transformAnnotationCall(
        annotationCall: FirAnnotationCall,
        data: Any?
    ): FirStatement = whileAnalysing(session, annotationCall) {
        when (val originalTypeRef = annotationCall.annotationTypeRef) {
            is FirResolvedTypeRef -> {
                when (annotationCall.annotationResolvePhase) {
                    FirAnnotationResolvePhase.Unresolved -> when (originalTypeRef) {
                        is FirErrorTypeRef -> return annotationCall.also { it.replaceAnnotationResolvePhase(FirAnnotationResolvePhase.Types) }
                        else -> shouldNotBeCalled()
                    }
                    FirAnnotationResolvePhase.CompilerRequiredAnnotations -> {
                        annotationCall.transformTypeArguments(this, data)
                        annotationCall.replaceAnnotationResolvePhase(FirAnnotationResolvePhase.Types)
                        val alternativeResolvedTypeRef =
                            originalTypeRef.delegatedTypeRef?.transformSingle(this, data) ?: return annotationCall
                        val coneTypeFromCompilerRequiredPhase = originalTypeRef.coneType
                        val coneTypeFromTypesPhase = alternativeResolvedTypeRef.coneType
                        if (coneTypeFromTypesPhase != coneTypeFromCompilerRequiredPhase) {
                            val errorTypeRef = buildErrorTypeRef {
                                source = originalTypeRef.source
                                coneType = coneTypeFromCompilerRequiredPhase
                                annotations += originalTypeRef.annotations
                                delegatedTypeRef = originalTypeRef.delegatedTypeRef
                                diagnostic = ConeAmbiguouslyResolvedAnnotationFromPlugin(
                                    coneTypeFromCompilerRequiredPhase,
                                    coneTypeFromTypesPhase
                                )
                            }
                            annotationCall.replaceAnnotationTypeRef(errorTypeRef)
                        }
                    }
                    FirAnnotationResolvePhase.Types -> {}
                }
            }
            else -> {
                val transformedTypeRef = originalTypeRef.transformSingle(this, data)
                annotationCall.transformTypeArguments(this, data)
                annotationCall.replaceAnnotationResolvePhase(FirAnnotationResolvePhase.Types)
                annotationCall.replaceAnnotationTypeRef(transformedTypeRef)
            }
        }

        return annotationCall
    }

    inline fun <T> withScopeCleanup(crossinline l: () -> T): T {
        val scopesBeforeSnapshot = scopes
        val scopesBeforeBeforeSnapshot = scopesBefore
        scopesBefore = scopesBeforeSnapshot

        val staticScopesBeforeSnapshot = staticScopes
        val staticScopesBeforeBeforeSnapshot = staticScopesBefore
        staticScopesBefore = staticScopesBeforeSnapshot

        return try {
            l()
        } finally {
            scopes = scopesBeforeSnapshot
            scopesBefore = scopesBeforeBeforeSnapshot
            staticScopes = staticScopesBeforeSnapshot
            staticScopesBefore = staticScopesBeforeBeforeSnapshot
        }
    }

    private fun resolveClassContent(
        firClass: FirClass,
        data: Any?
    ): FirStatement = withClassScopes(
        firClass,
        actionInsideStaticScope = {
            withScopeCleanup {
                firClass.transformAnnotations(this, null)

                if (firClass is FirRegularClass) {
                    addTypeParametersScope(firClass)
                }

                // ConstructedTypeRef should be resolved only with type parameters, but not with nested classes and classes from supertypes
                for (declaration in firClass.declarations) {
                    when (declaration) {
                        is FirConstructor -> transformDelegatedConstructorCall(declaration)
                        is FirField -> {
                            if (declaration.origin == FirDeclarationOrigin.Synthetic.DelegateField) {
                                transformDelegateField(declaration)
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    ) {
        // Note that annotations are still visited here
        // again, although there's no need in it
        transformElement(firClass, data)
    }

    fun transformDelegatedConstructorCall(constructor: FirConstructor) {
        constructor.delegatedConstructor?.let(this::resolveConstructedTypeRefForDelegatedConstructorCall)
    }

    fun transformDelegateField(field: FirField) {
        field.transformReturnTypeRef(this, null)
    }

    fun removeOuterTypeParameterScope(firClass: FirClass): Boolean = !firClass.isInner && !firClass.isLocal

    /**
     * Changes to the order of scopes should also be reflected in
     * [org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.BodyResolveContext.withScopesForClass].
     * Otherwise, we get different behavior between type resolve and body resolve phases.
     */
    inline fun <R> withClassScopes(
        firClass: FirClass,
        crossinline actionInsideStaticScope: () -> Unit = {},
        crossinline action: () -> R,
    ): R = withScopeCleanup {
        // Remove type parameter scopes for classes that are neither inner nor local
        if (removeOuterTypeParameterScope(firClass)) {
            this.scopes = staticScopes
        }

        actionInsideStaticScope()

        // ? Is it Ok to use original file session here ?
        val superTypes = lookupSuperTypes(
            firClass,
            lookupInterfaces = false,
            deep = true,
            substituteTypes = true,
            useSiteSession = session
        ).asReversed()

        val scopesToAdd = mutableListOf<FirScope>()
        // Only needed with ImprovedTypeParameterCapturing, otherwise static scopes are computed by addScopes
        // TODO(KT-92505) Unlike SUPER_TYPES (see createOtherScopesForNestedClassesOrCompanion) and BODY_RESOLVE,
        //  objects aren't treated specially here
        val staticScopesToAdd = if (LanguageFeature.ImprovedTypeParameterCapturing.isEnabled()) mutableListOf<FirScope>() else null

        for (superType in superTypes) {
            superType.lookupTag.getNestedClassifierScope(session, scopeSession)?.let { nestedClassifierScope ->
                scopesToAdd.add(nestedClassifierScope.wrapNestedClassifierScopeWithSubstitutionForSuperType(superType, session))
                staticScopesToAdd?.add(nestedClassifierScope.wrapNestedClassifierScopeWithoutSubstitution())
            }
        }

        if (firClass is FirRegularClass) {
            // Companion scope is added before static scope,
            // i.e., static scope is checked first during resolution (scopes are in reverse order).
            // This is because we can qualify companion scope using `Companion.` if we want to explicitly refer to a declaration in the
            // companion.
            firClass.companionObjectSymbol?.fir
                ?.let(session::nestedClassifierScope)
                ?.let {
                    scopesToAdd.add(it)
                    staticScopesToAdd?.add(it)
                }

            session.nestedClassifierScope(firClass)?.let {
                scopesToAdd.add(it)
                staticScopesToAdd?.add(it.wrapNestedClassifierScopeWithoutSubstitution())
            }

            if (staticScopesToAdd != null) {
                if (firClass.typeParameters.isNotEmpty()) {
                    scopesToAdd.add(FirMemberTypeParameterScope(firClass))
                }
                scopes = scopes.addingAll(scopesToAdd)
                staticScopes = staticScopes.addingAll(staticScopesToAdd)
            } else {
                addScopes(scopesToAdd)
                addTypeParametersScope(firClass)
            }
        } else {
            session.nestedClassifierScope(firClass)?.let {
                scopesToAdd.add(it)
                staticScopesToAdd?.add(it.wrapNestedClassifierScopeWithoutSubstitution())
            }

            if (staticScopesToAdd != null) {
                scopes = scopes.addingAll(scopesToAdd)
                staticScopes = staticScopes.addingAll(staticScopesToAdd)
            } else {
                addScopes(scopesToAdd)
            }
        }

        action()
    }

    private fun resolveConstructedTypeRefForDelegatedConstructorCall(
        delegatedConstructorCall: FirDelegatedConstructorCall
    ) {
        delegatedConstructorCall.replaceConstructedTypeRef(delegatedConstructorCall.constructedTypeRef.transformSingle(this, null))
        delegatedConstructorCall.transformCalleeReference(this, null)
    }

    fun addTypeParametersScope(firMemberDeclaration: FirMemberDeclaration) {
        if (firMemberDeclaration.typeParameters.isNotEmpty()) {
            scopes = scopes.adding(FirMemberTypeParameterScope(firMemberDeclaration))
        }
    }

    fun addScopes(list: List<FirScope>) {
        // small optimization to skip unnecessary allocations
        val scopesAreTheSame = scopes === staticScopes

        scopes = scopes.addingAll(list)
        staticScopes = if (scopesAreTheSame) scopes else staticScopes.addingAll(list)
    }

    /**
     * Filters annotations by target.
     * For example, in the following snippet the annotation may apply to the constructor value parameter, the property or the underlying field:
     * ```
     * class Foo(@Ann val x: String)
     * ```
     * This ambiguity may be resolved by specifying the use-site explicitly, i.e. `@field:Ann` or by analysing the allowed targets from
     * the [kotlin.annotation.Target] meta-annotation.
     * In latter case, the method will ensure that the annotation is moved to the correct element (field or parameter) or left at the property.
     */
    private fun FirVariable.moveOrDeleteIrrelevantAnnotations() {
        if (annotations.isEmpty()) return
        replaceAnnotations(annotations.filter { annotation ->
            when (annotation.useSiteTarget) {
                null -> annotation.multiplexWithoutUseSiteTarget(this)
                ALL -> annotation.multiplexWithAllUseSiteTarget(this)
                else -> true
            }
        })
    }

    private fun FirAnnotation.multiplexWithoutUseSiteTarget(
        annotated: FirDeclaration
    ): Boolean {
        val allowedTargets = useSiteTargetsFromMetaAnnotation(session)
        return when (annotated) {
            // If parameter is allowed, we apply annotation to it in the first turn, independent of the targeting mode
            is FirValueParameter -> {
                CONSTRUCTOR_PARAMETER in allowedTargets
            }
            is FirProperty if annotated.fromPrimaryConstructor == true && CONSTRUCTOR_PARAMETER in allowedTargets -> {
                when {
                    LanguageFeature.PropertyParamAnnotationDefaultTargetMode.isDisabled() -> {
                        false
                    }
                    // In the property-param mode,
                    // we should apply annotation also to the property (or to the field) if it's allowed
                    PROPERTY in allowedTargets -> {
                        // Because
                        // useSiteTarget == null && annotated is FirProperty && annotated.fromPrimaryConstructor == true && CONSTRUCTOR_PARAMETER in allowedTargets
                        // we know that the annotation is also on the constructor parameter, so this annotation gets a fake source kind
                        setFakeSourceKind()
                        true
                    }
                    annotated.backingField != null && propertyAnnotationShouldBeMovedToField(allowedTargets) -> {
                        if (classDeclarationsStack.lastOrNull()?.classKind != ClassKind.ANNOTATION_CLASS) {
                            val backingField = annotated.backingField!!
                            // Same as above,
                            // we know that the annotation is also on the constructor parameter, so this one gets a fake source kind
                            setFakeSourceKind()
                            backingField.replaceAnnotations(backingField.annotations + this)
                        }
                        false
                    }
                    else -> false
                }
            }
            // Otherwise (for a regular property or for a constructor property if annotation isn't applicable to parameter),
            // we simply choose between a property and a field
            is FirProperty if annotated.backingField != null && propertyAnnotationShouldBeMovedToField(allowedTargets) -> {
                val backingField = annotated.backingField!!
                backingField.replaceAnnotations(backingField.annotations + this)
                false
            }
            // Here we can come with a regular (non-constructor) property without a backing field,
            // or with some other non-parameter variable
            else -> {
                true
            }
        }
    }

    private fun FirAnnotation.multiplexWithAllUseSiteTarget(
        annotated: FirDeclaration
    ): Boolean {
        if (LanguageFeature.AnnotationAllUseSiteTarget.isDisabled()) {
            return true
        }
        val allowedTargets = useSiteTargetsFromMetaAnnotation(session)
        return when (annotated) {
            is FirValueParameter -> {
                CONSTRUCTOR_PARAMETER in allowedTargets
            }
            is FirProperty -> {
                var addedSomewhere = false

                fun FirCallableDeclaration.addAnnotationWithoutUseSiteTarget(annotation: FirAnnotation) {
                    val copy = if (annotation is FirAnnotationCall) {
                        buildAnnotationCallCopy(annotation) {
                            useSiteTarget = null
                        }
                    } else {
                        buildAnnotationCopy(annotation) {
                            useSiteTarget = null
                        }
                    }
                    replaceAnnotations(annotations + copy)

                    if (addedSomewhere || PROPERTY in allowedTargets) {
                        // This is definitely not the only instance of the annotation, so we apply the fake source kind
                        copy.setFakeSourceKind()
                    }

                    addedSomewhere = true
                }

                if (FIELD in allowedTargets && annotated.delegate == null) {
                    annotated.backingField?.addAnnotationWithoutUseSiteTarget(this)
                }
                if (PROPERTY_GETTER in allowedTargets) {
                    annotated.getter?.addAnnotationWithoutUseSiteTarget(this)
                }
                if (annotated.isVar && SETTER_PARAMETER in allowedTargets) {
                    annotated.setter?.valueParameters?.firstOrNull()?.addAnnotationWithoutUseSiteTarget(this)
                }
                if (CONSTRUCTOR_PARAMETER in allowedTargets && annotated.fromPrimaryConstructor == true) {
                    // It's already on a constructor parameter, but we set the flag to prevent reporting an error
                    addedSomewhere = true
                    // Because
                    // useSiteTarget == ALL && annotated is FirProperty && annotated.fromPrimaryConstructor == true && CONSTRUCTOR_PARAMETER in allowedTargets
                    // we know that the annotation is also on the constructor parameter, so this annotation gets a fake source kind
                    setFakeSourceKind()
                }
                // If annotation isn't applicable anywhere or the property is delegated, we keep it at property to report an error later
                PROPERTY in allowedTargets || !addedSomewhere || annotated.delegate != null
            }
            else -> {
                true
            }
        }
    }

    @OptIn(FirImplementationDetail::class)
    private fun FirAnnotation.setFakeSourceKind() {
        replaceSource(source?.fakeElement(KtFakeSourceElementKind.AnnotationCopyFromConstructorParameter))
    }

    /**
     * @param allowedTargets allowed use-site targets of a given property annotation
     * @return true if the given annotation on a property (initially placed there during raw FIR building)
     * is in fact inapplicable to properties, but applicable to fields.
     */
    private fun propertyAnnotationShouldBeMovedToField(allowedTargets: Set<AnnotationUseSiteTarget>): Boolean =
        (FIELD in allowedTargets || PROPERTY_DELEGATE_FIELD in allowedTargets) && PROPERTY !in allowedTargets
}
