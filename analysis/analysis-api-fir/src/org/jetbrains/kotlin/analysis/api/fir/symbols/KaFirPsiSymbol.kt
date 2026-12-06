/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiMember
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.base.KaContextReceiver
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirAnnotationListForDeclaration
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirEmptyAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.components.firSymbolBuilder
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirPsiSymbolPointer
import org.jetbrains.kotlin.analysis.api.fir.utils.inferReturnTypeByPsi
import org.jetbrains.kotlin.analysis.api.fir.utils.withSymbolAttachment
import org.jetbrains.kotlin.analysis.api.fir.visibilityByModifiers
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibrarySourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.kaModule
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.builtinTypes
import org.jetbrains.kotlin.analysis.api.types.defaultType
import org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.resolveToFirSymbolOfType
import org.jetbrains.kotlin.asJava.classes.lazyPub
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.utils.isOverride
import org.jetbrains.kotlin.fir.extensions.declarationGenerators
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.extensions.statusTransformerExtensions
import org.jetbrains.kotlin.fir.extensions.supertypeGenerators
import org.jetbrains.kotlin.fir.realPsi
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.toRegularClassSymbol
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * A [KaFirSymbol] that is possibly backed by some [PsiElement] and builds [firSymbol] lazily (by convention),
 * allowing some properties to be calculated without the need to build a [firSymbol].
 */
internal interface KaFirPsiSymbol<out P : PsiElement, out S : FirBasedSymbol<*>> : KaFirSymbol<S> {
    /**
     * The [PsiElement] which can be used as a source of truth for some other property implementations.
     *
     * It can be as an element from a source file, or an element from a library.
     */
    val backingPsi: P?

    /**
     * The lazy implementation of [FirBasedSymbol].
     *
     * The implementation is either built on top of [backingPsi] or provided during creation.
     *
     * @see firSymbol
     */
    val lazyFirSymbol: Lazy<S>

    /**
     * The origin should be provided without using [firSymbol], if possible.
     */
    abstract override val origin: KaSymbolOrigin

    override val firSymbol: S get() = lazyFirSymbol.value
}

internal val FirBasedSymbol<*>.backingPsiIfApplicable: PsiElement?
    get() {
        if (origin == FirDeclarationOrigin.Synthetic.TypeAliasConstructor) return null

        return fir.realPsi
    }

internal interface KaFirKtBasedSymbol<out P : KtElement, out S : FirBasedSymbol<*>> : KaFirPsiSymbol<P, S> {
    override val origin: KaSymbolOrigin get() = entryPointImplementation { psiOrSymbolOrigin() }
}

internal fun KaFirPsiSymbol<*, *>.psiOrSymbolHashCode(): Int = backingPsi?.hashCode() ?: symbolHashCode()
internal fun KaFirPsiSymbol<*, *>.psiOrSymbolEquals(other: Any?): Boolean {
    if (this === other) return true
    if (other == null || other::class != this::class) return false

    val backingPsi = backingPsi
    val otherBackingPsi = (other as KaFirPsiSymbol<*, *>).backingPsi
    when {
        // Both elements are null, so we cannot compare them
        backingPsi == null && otherBackingPsi == null -> return firSymbol == other.firSymbol

        // Special handling for Java declarations as we cannot guarantee their identity
        backingPsi is PsiMember || otherBackingPsi is PsiMember -> {
            return backingPsi != null &&
                    otherBackingPsi != null &&
                    backingPsi.manager.areElementsEquivalent(backingPsi, otherBackingPsi)
        }

        backingPsi !== otherBackingPsi -> return false
    }

    if (backingPsi !is KtElement) {
        errorWithAttachment("Unexpected backingPsi class: ${backingPsi?.let { it::class.simpleName }}") {
            withPsiEntry("backingPsi", backingPsi)
            withSymbolAttachment("this", this@psiOrSymbolEquals)
        }
    }

    // Source PSI elements represents only source symbols
    if (!backingPsi.cameFromKotlinLibrary) return true

    // As library elements may represent both library and source symbols at once, we have to check the FIR symbol equals
    return firSymbol == other.firSymbol
}

/**
 * Provides [KaAnnotationList] for the given symbol.
 *
 * [anchorPsi] is used for the PSI-based optimization, set to [backingPsi] by default.
 * In rare cases, a custom [anchorPsi] could be provided when annotations are not placed directly on the [backingPsi].
 * E.g., some anonymous declarations with [KtAnnotated] backing PSI could have no annotation entries or not be a subject of
 * some [KtAnnotatedExpression]. Instead, the corresponding annotations are placed on some parent PSI expression instead.
 * Then, this PSI parent should be provided as [anchorPsi].
 * See [KaFirAnonymousObjectSymbol.annotations] and [KaFirAnonymousFunctionSymbol.annotations] as examples.
 */
context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<*, *>.psiOrSymbolAnnotationList(anchorPsi: KtElement? = backingPsi): KaAnnotationList {
    if (anchorPsi?.hasAnnotations == false) {
        return KaFirEmptyAnnotationList(this.token)
    }

    return KaFirAnnotationListForDeclaration.create(firSymbol)
}

/**
 * Returns whether [this] has any annotation entries.
 * If [this] is [KtAnnotated] with non-empty annotation entries, immediately returns `true`.
 *
 * Otherwise, recursively unwraps [KtLabeledExpression] and [KtParenthesizedExpression] parents
 * until the first [KtAnnotatedExpression] with some annotation entries.
 * If such a [KtAnnotatedExpression] parent is found, returns `true`.
 * Otherwise, if there is no [KtAnnotatedExpression] parent with annotations or there is some other parent on the path, returns `false`.
 *
 * Note that stopping on [KtAnnotatedExpression] and not just [KtAnnotated] is vital.
 * If the recursion handled [KtAnnotated] instead, it could just accidentally take
 * annotations from the enclosing declaration.
 */
private val KtElement.hasAnnotations: Boolean
    get() {
        (this as? KtAnnotated)?.annotationEntries?.ifNotEmpty {
            return true
        }

        return when (val parent = parent) {
            /**
             * Some malformed annotations might have no entries.
             * In such cases, a deeper search is needed.
             */
            is KtAnnotatedExpression -> parent.annotationEntries.isNotEmpty() || parent.hasAnnotations
            is KtLabeledExpression -> parent.hasAnnotations
            is KtParenthesizedExpression -> parent.hasAnnotations
            else -> false
        }
    }

context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtCallableDeclaration, FirCallableSymbol<*>>.createContextReceivers(): List<KaContextReceiver> {
    val psi = backingPsi
    if (psi != null && psi.modifierList?.contextParameterList == null) return emptyList()

    return firSymbol.createContextReceivers()
}

/**
 * We cannot optimize super types by psi if at least one compiler plugin may generate additional types
 */
context(analysisSession: KaFirSession)
private fun hasCompilerPluginForSupertypes(declaration: KtClassOrObject): Boolean {
    val declarationSiteModule = declaration.kaModule
    val declarationSiteSession = analysisSession.resolutionFacade.getSessionFor(declarationSiteModule)
    return declarationSiteSession.extensionService.supertypeGenerators.isNotEmpty()
}

/**
 * We cannot optimize some declaration creations if at least one compiler plugin may generate additional declarations
 */
context(analysisSession: KaFirSession)
internal fun hasDeclarationGeneratorCompilerPlugin(declaration: KtClassOrObject): Boolean {
    val declarationSiteModule = declaration.kaModule
    val declarationSiteSession = analysisSession.resolutionFacade.getSessionFor(declarationSiteModule)
    return declarationSiteSession.extensionService.declarationGenerators.isNotEmpty()
}

/**
 * We cannot optimize the status by psi if at least one compiler plugin may transform it
 */
context(analysisSession: KaFirSession)
internal fun hasDeclarationStatusCompilerPlugin(declaration: KtDeclaration): Boolean {
    val declarationSiteModule = declaration.kaModule
    val declarationSiteSession = analysisSession.resolutionFacade.getSessionFor(declarationSiteModule)
    return declarationSiteSession.extensionService.statusTransformerExtensions.isNotEmpty()
}

/**
 * Executes [action] if the declaration has no compiler plugin that may transform its status.
 *
 * @see hasDeclarationStatusCompilerPlugin
 */
@OptIn(ExperimentalContracts::class)
context(symbol: KaFirSymbol<*>)
internal inline fun <T> KtDeclaration.ifNoStatusCompilerPluginPresent(action: () -> T): T? {
    contract { callsInPlace(action, InvocationKind.AT_MOST_ONCE) }

    return if (hasDeclarationStatusCompilerPlugin(this, analysisSession = symbol.analysisSession)) {
        null
    } else {
        action()
    }
}

/**
 * Determines the visibility of a callable declaration based on its PSI structure if possible.
 *
 * @param isOverride whether [this] declaration overrides something
 */
context(symbol: KaFirSymbol<*>)
internal fun KtCallableDeclaration.psiBasedVisibility(isOverride: () -> Boolean): Visibility? = when (this) {
    is KtNamedFunction if isLocal -> Visibilities.Local
    is KtProperty if isLocal -> Visibilities.Local
    else -> visibilityByModifiers
} ?: ifNoStatusCompilerPluginPresent {
    Visibilities.Public.takeUnless { isOverride() }
}

/**
 * Determines the default modality of a callable declaration based on its PSI structure if possible.
 *
 * @param isOverride whether [this] declaration overrides something
 */
context(symbol: KaFirSymbol<*>)
internal fun KtCallableDeclaration.psiBasedDefaultKaModality(
    isOverride: () -> Boolean,
): KaSymbolModality? = ifNoStatusCompilerPluginPresent {
    val containingClassOrObject = containingClassOrObject
    when {
        containingClassOrObject == null -> KaSymbolModality.FINAL
        containingClassOrObject is KtClass && containingClassOrObject.isInterface() -> {
            when {
                hasModifier(KtTokens.PRIVATE_KEYWORD) -> KaSymbolModality.FINAL
                this is KtNamedFunction && !hasBody() -> KaSymbolModality.ABSTRACT
                this is KtProperty && !hasBody() -> KaSymbolModality.ABSTRACT
                else -> KaSymbolModality.OPEN
            }
        }

        isOverride() -> KaSymbolModality.OPEN
        else -> KaSymbolModality.FINAL
    }
}

context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtClassOrObject, FirClassSymbol<*>>.createSuperTypes(): List<KaType> {
    /**
     * There is no so much profit to analyze PSI from libraries, but it requires additional logic
     * as we may have additional providers like [org.jetbrains.kotlin.fir.deserialization.FirDeserializationExtension]
     * or [org.jetbrains.kotlin.fir.deserialization.addCloneForArrayIfNeeded].
     */
    val backingPsi = ifSource { backingPsi }

    if (backingPsi?.superTypeListEntries?.isNotEmpty() != false || hasCompilerPluginForSupertypes(backingPsi, analysisSession = analysisSession)) {
        return firSymbol.superTypesList()
    }

    // An error class implicitly extends `kotlin.RichError`, which its PSI doesn't show
    if (backingPsi.hasModifier(KtTokens.ERROR_KEYWORD)) {
        return firSymbol.superTypesList()
    }

    val specialSuperType = when {
        backingPsi !is KtClass || this !is KaNamedClassSymbol -> null
        backingPsi.isAnnotation() -> builtinTypes.annotationType
        backingPsi.isEnum() -> {
            val enumFirSymbol = analysisSession.firSession.builtinTypes.enumType.toRegularClassSymbol(analysisSession.firSession)
                ?: return firSymbol.superTypesList() // something goes wrong here

            val enumKaSymbol = firSymbolBuilder.classifierBuilder.buildNamedClassSymbol(enumFirSymbol)
            typeCreator.classType(enumKaSymbol) {
                invariantTypeArgument(defaultType)
            }
        }

        backingPsi.isData() && JvmStandardClassIds.Annotations.JvmRecord in annotations -> {
            val jvmRecordSymbol = findClass(JvmStandardClassIds.Java.Record)
            jvmRecordSymbol?.defaultType
        }

        else -> when (classId) {
            StandardClassIds.Any, StandardClassIds.Nothing -> return emptyList()
            else -> null
        }
    }

    return listOf(specialSuperType ?: builtinTypes.any)
}

/**
 * Currently, the compiled file can represent both library and non-library origin depending on the `preferBinary`
 * parameter from [org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.cache.LLFirSessionCache.getSession].
 *
 * So, depending on it, we may represent one decompiled file as [KaSymbolOrigin.SOURCE] and as [KaSymbolOrigin.LIBRARY]
 * at the same time.
 */
internal fun <P : KtElement> KaFirPsiSymbol<P, *>.psiOrSymbolOrigin(): KaSymbolOrigin {
    val backingPsi = backingPsi
    return when {
        backingPsi == null -> symbolOrigin()
        backingPsi.cameFromKotlinLibrary -> symbolOrigin()
        else -> KaSymbolOrigin.SOURCE
    }
}

internal val KtElement.cameFromKotlinLibrary: Boolean get() = containingKtFile.isCompiled

/**
 * Executes [action] if the [KaFirPsiSymbol.backingPsi] exists and came from a source file.
 */
@OptIn(ExperimentalContracts::class)
internal inline fun <R> KaFirPsiSymbol<*, *>.ifSource(action: () -> R): R? {
    contract {
        callsInPlace(action, InvocationKind.AT_MOST_ONCE)
    }

    return if ((backingPsi as? KtElement)?.cameFromKotlinLibrary != false) null else action()
}

/**
 * Potentially, we may use [KaFirKtBasedSymbol.backingPsi] to create [org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirPsiSymbolPointer] for library elements as well,
 * but it triggers AST tree calculation.
 *
 * Another potential issue: the library PSI may represent both [KaSymbolOrigin.SOURCE] and as [KaSymbolOrigin.LIBRARY],
 * so it is not so simple to distinguish between them to restore the correct symbol.
 */
internal inline fun <reified S : KaSymbol> KaFirKtBasedSymbol<*, *>.psiBasedSymbolPointerOfTypeIfSource(): KaSymbolPointer<S>? {
    return ifSource {
        backingPsi?.let {
            KaFirPsiSymbolPointer(it, S::class, this as S)
        }
    }
}

context(analysisSession: KaFirSession)
internal inline fun <reified S : FirBasedSymbol<*>> lazyFirSymbol(declaration: KtDeclaration): Lazy<S> = lazyPub {
    declaration.resolveToFirSymbolOfType<S>(analysisSession.resolutionFacade)
}

/**
 * This function is a workaround for the KT-70728 issue.
 *
 * The problem is that library sources share the underlying PSI with binary modules, and
 * the use site session is not enough to build the correct FIR from PSI.
 * Hence, we cannot, for instance, use [createKaValueParameters] from a library source PSI as
 * it may create a FIR from unrelated module, and we will have an inconsistency.
 */
@OptIn(ExperimentalContracts::class)
internal inline fun <R> KaFirPsiSymbol<*, *>.ifNotLibrarySource(action: () -> R): R? {
    contract {
        callsInPlace(action, InvocationKind.AT_MOST_ONCE)
    }

    return if (analysisSession.useSiteModule is KaLibrarySourceModule) null else action()
}

context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtCallableDeclaration, *>.createKaValueParameters(): List<KaValueParameterSymbol>? =
    ifNotLibrarySource {
        backingPsi?.valueParameters?.map { it.symbol as KaValueParameterSymbol }
    }

context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtCallableDeclaration, *>.createKaContextParameters(): List<KaContextParameterSymbol>? =
    ifNotLibrarySource {
        val psi = backingPsi as? KtTypeParameterListOwnerStub<*> ?: return null // no psi
        val lists = psi.modifierList
            ?.contextParameterLists
            ?.takeIf { it.isNotEmpty() }
            ?: return emptyList() // no context receivers/parameters

        lists.flatMap { list ->
            val contextParameters = list.contextParameters
            if (contextParameters.isNotEmpty()) {
                contextParameters.map { it.symbol as KaContextParameterSymbol }
            } else {
                list.contextReceivers().map { it.symbol }
            }
        }
    }

context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtTypeParameterListOwner, *>.createKaTypeParameters(): List<KaTypeParameterSymbol>? =
    ifNotLibrarySource {
        val backingPsi = backingPsi ?: return@ifNotLibrarySource null
        val typeParameters = backingPsi.typeParameters.map { it.symbol }

        val danglingTypeConstraintSubjects = backingPsi.danglingTypeConstraintSubjects()
        if (danglingTypeConstraintSubjects.isEmpty()) {
            typeParameters
        } else {
            typeParameters + danglingTypeConstraintSubjects.map { KaFirDanglingTypeParameterSymbol(it, analysisSession) }
        }
    }

/**
 * Returns the return type of the declaration, inferred from its PSI if possible.
 */
context(analysisSession: KaFirSession)
internal fun KaFirKtBasedSymbol<KtDeclaration, FirCallableSymbol<*>>.createReturnType(): KaType =
    backingPsi?.inferReturnTypeByPsi(analysisSession = analysisSession) ?: firSymbol.returnType()

/**
 * Callable from libraries don't have the override flag as it is not preserved in the metadata
 */
context(analysisSession: KaFirSession)
internal val KaFirKtBasedSymbol<KtCallableDeclaration, FirCallableSymbol<*>>.isOverrideWithWorkaround: Boolean
    get() {
        require(this is KaCallableSymbol)
        if (isTopLevel) {
            return false
        }

        val isOverride = ifSource { backingPsi }?.let { declaration ->
            val hasModifier = declaration.hasModifier(KtTokens.OVERRIDE_KEYWORD)
            when {
                hasModifier -> true
                !hasDeclarationStatusCompilerPlugin(declaration, analysisSession = analysisSession) -> false
                else -> null
            }
        } ?: firSymbol.isOverride // Resolved status is needed as compiler plugins might add the modifier

        // A workaround for the case when the library declaration is analyzed as sources
        return isOverride || origin == KaSymbolOrigin.LIBRARY && directlyOverriddenSymbols.any()
    }
