/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.analysis.api.impl.base.util.withPsiEntry
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.FirDesignation
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.bodyBlock
import org.jetbrains.kotlin.analysis.low.level.api.fir.projectStructure.llFirModuleData
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.codeFragment
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.errorWithFirSpecificEntries
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.builder.BodyBuildingMode
import org.jetbrains.kotlin.fir.builder.PsiRawFirBuilder
import org.jetbrains.kotlin.fir.builder.buildDestructuringVariable
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.isCompanionBlockMember
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.expressions.FirMultiDelegatedConstructorCall
import org.jetbrains.kotlin.fir.references.FirSuperReference
import org.jetbrains.kotlin.fir.scopes.FirScopeProvider
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.FirTypeRef
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.name.NameUtils
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

/**
 * Builds the raw FIR of a single non-local declaration, including its body, converting as little of the rest of the file as possible.
 *
 * In a file built with [BodyBuildingMode.LAZY_BODIES], bodies, initializers and similar parts are lazy placeholders. To calculate them
 * for a declaration, [FirLazyBodiesCalculator] converts the declaration again with this builder and moves these parts from the copy to
 * the original declaration. Because they end up in the original declaration, the builder binds them to it rather than to the copy:
 * they use the symbol of the original declaration as their container, `return` expressions target the original function or
 * accessors, and local classes capture the original type parameters.
 *
 * Instead of converting the containing declarations, the builder restores the context that the declaration needs from them: the
 * class names and type parameters come from the path of the [FirDesignation], and the companion block around the declaration from
 * the original declaration.
 */
internal class RawFirNonLocalDeclarationBuilder private constructor(
    session: FirSession,
    baseScopeProvider: FirScopeProvider,
    private val originalDeclaration: FirDeclaration,
    private val declarationToBuild: KtElement,
    private val declarationsToRebind: List<FirDeclaration>,
    private val convertedLeadingBodyStatements: ConvertedLeadingStatements?,
) : PsiRawFirBuilder(
    session = session,
    baseScopeProvider = baseScopeProvider,
    bodyBuildingMode = BodyBuildingMode.NORMAL,
    context = NonLocalFirBuilderContext(originalDeclaration),
) {
    companion object {
        fun buildWithSymbolRebind(
            session: FirSession,
            scopeProvider: FirScopeProvider,
            designation: FirDesignation,
            rootNonLocalDeclaration: KtAnnotated,
            convertedLeadingBodyStatements: ConvertedLeadingStatements?,
        ): FirDeclaration {
            val declarationsToRebind = when (val originalDeclaration = designation.target) {
                is FirFunction -> listOf(originalDeclaration)
                is FirProperty -> listOfNotNull(originalDeclaration.getter, originalDeclaration.setter)
                else -> emptyList()
            }

            return build(
                session = session,
                scopeProvider = scopeProvider,
                designation = designation,
                rootNonLocalDeclaration = rootNonLocalDeclaration,
                declarationsToRebind = declarationsToRebind,
                convertedLeadingBodyStatements = convertedLeadingBodyStatements,
            )
        }

        private fun build(
            session: FirSession,
            scopeProvider: FirScopeProvider,
            designation: FirDesignation,
            rootNonLocalDeclaration: KtElement,
            declarationsToRebind: List<FirDeclaration>,
            convertedLeadingBodyStatements: ConvertedLeadingStatements?,
        ): FirDeclaration {
            check(rootNonLocalDeclaration is KtDeclaration || rootNonLocalDeclaration is KtCodeFragment)

            val builder = RawFirNonLocalDeclarationBuilder(
                session = session,
                baseScopeProvider = scopeProvider,
                originalDeclaration = designation.target as FirDeclaration,
                declarationToBuild = rootNonLocalDeclaration,
                declarationsToRebind = declarationsToRebind,
                convertedLeadingBodyStatements = convertedLeadingBodyStatements,
            )

            builder.context.packageFqName = rootNonLocalDeclaration.containingKtFile.packageFqName
            @OptIn(PrivateForInline::class)
            builder.context.forcedContainerSymbol = designation.target.symbol

            return builder.moveNext(designation.path.iterator(), containingDeclaration = null)
        }
    }

    /**
     * The body block of the [declarationToBuild] that starts with the [convertedLeadingBodyStatements].
     */
    private val bodyBlockWithConvertedLeadingStatements: KtBlockExpression? =
        if (convertedLeadingBodyStatements != null) (declarationToBuild as KtDeclaration).bodyBlock else null

    override fun getConvertedLeadingStatements(block: KtBlockExpression): ConvertedLeadingStatements? {
        return if (block === bodyBlockWithConvertedLeadingStatements) convertedLeadingBodyStatements else null
    }

    override fun bindFunctionTarget(target: FirFunctionTarget, function: FirFunction) {
        super.bindFunctionTarget(target, computeRebindTarget(function) as? FirFunction ?: function)
    }

    /**
     * @return [FirFunction] if another function should be used instead of [declaration] for [FirFunctionTarget]
     *
     * @see bindFunctionTarget
     * @see declarationsToRebind
     */
    private fun computeRebindTarget(declaration: FirDeclaration): FirDeclaration? {
        if (declarationsToRebind.isEmpty()) return null
        val realPsi = declaration.realPsi
        if (realPsi != null) {
            return declarationsToRebind.firstOrNull { it.realPsi == realPsi }
        }

        val accessor = declaration as? FirPropertyAccessor ?: return null
        val accessorPsi = accessor.psi ?: return null

        return declarationsToRebind.firstOrNull { it is FirPropertyAccessor && it.isGetter == accessor.isGetter && it.psi == accessorPsi }
    }

    private inner class VisitorWithReplacement(private val containingClass: FirRegularClass?) : Visitor() {
        fun convertDestructuringDeclaration(element: KtDestructuringDeclaration, containingDeclaration: FirDeclaration?): FirVariable {
            return if (containingDeclaration is FirScript) {
                context.withContainerSymbol(containingDeclaration.symbol) {
                    // Annotations from script destructuring declarations are linked to the script itself
                    buildScriptDestructuringDeclaration(element)
                }
            } else {
                buildNonLocalDestructuringDeclarationContainer(element)
            }
        }

        fun convertDestructuringDeclarationEntry(element: KtDestructuringDeclarationEntry): FirVariable {
            requireIsInstance<FirProperty>(originalDeclaration)

            val container = originalDeclaration.destructuringDeclarationContainerVariable?.fir
            requireWithAttachment(container != null, { "Container is not found" }) {
                withFirEntry("originalDeclaration", originalDeclaration)
                withPsiEntry("element", element)
            }

            return buildDestructuringVariable(
                context,
                moduleData = baseModuleData,
                container = container,
                element,
                kind = with(element.destructuringDeclaration) {
                    destructuringKindOf(hasSquareBrackets = hasSquareBrackets(), isFullForm = isFullForm)
                },
                forceLocal = false,
                index = element.index(),
                configure = { configureNonLocalDestructuringDeclarationEntry(it, container) },
            )
        }

        private fun KtDestructuringDeclarationEntry.index(): Int = destructuringDeclaration.entries.indexOf(this)

        fun convertAnonymousInitializer(element: KtAnonymousInitializer, containingDeclaration: FirDeclaration): FirAnonymousInitializer {
            return buildAnonymousInitializer(element, containingDeclaration.symbol)
        }

        private fun extractContructorConversionParams(
            classOrObject: KtClassOrObject,
            constructor: KtConstructor<*>?,
        ): ConstructorConversionParams {
            val typeParameters = mutableListOf<FirTypeParameterRef>()
            context.appendOuterTypeParameters(ignoreLastLevel = false, typeParameters)
            val containingClass = this.containingClass ?: errorWithAttachment("Constructor outside of class") {
                withPsiEntry("constructor", constructor, baseSession.llFirModuleData.ktModule)
            }
            val selfType = classOrObject.toDelegatedSelfType(typeParameters, containingClass.symbol)
            val allSuperTypeCallEntries = classOrObject.superTypeListEntries.filterIsInstance<KtSuperTypeCallEntry>()
            val superTypeCallEntry = allSuperTypeCallEntries.lastOrNull()
            return ConstructorConversionParams(superTypeCallEntry, selfType, typeParameters, allSuperTypeCallEntries)
        }

        override fun visitSecondaryConstructor(constructor: KtSecondaryConstructor, data: FirElement?): FirElement {
            val classOrObject = constructor.getContainingClassOrObject()
            val params = extractContructorConversionParams(classOrObject, constructor)
            val delegatedTypeRef = (originalDeclaration as FirConstructor).delegatedConstructor?.constructedTypeRef ?: params.selfType
            return constructor.toFirConstructor(
                delegatedTypeRef,
                params.selfType,
                classOrObject,
                params.typeParameters,
            )
        }

        fun processPrimaryConstructor(classOrObject: KtClassOrObject, constructor: KtPrimaryConstructor?): FirElement {
            val params = extractContructorConversionParams(classOrObject, constructor)
            val firConstructor = originalDeclaration as FirConstructor
            val allSuperTypeCallEntries = if (params.allSuperTypeCallEntries.size <= 1) {
                params.allSuperTypeCallEntries.map { it to firConstructor.delegatedConstructor!!.constructedTypeRef }
            } else {
                params.allSuperTypeCallEntries.zip((firConstructor.delegatedConstructor as FirMultiDelegatedConstructorCall).delegatedConstructorCalls.map { it.constructedTypeRef })
            }
            val newConstructor = constructor.toFirConstructor(
                params.superTypeCallEntry,
                firConstructor.delegatedConstructor?.constructedTypeRef,
                params.selfType,
                classOrObject,
                params.typeParameters,
                allSuperTypeCallEntries,
                firConstructor.delegatedConstructor == null,
                copyConstructedTypeRefWithImplicitSource = false,
            )
            val delegatedConstructor = firConstructor.delegatedConstructor
            if (delegatedConstructor is FirMultiDelegatedConstructorCall) {
                for ([oldExcessiveDelegate, newExcessiveDelegate] in delegatedConstructor.delegatedConstructorCalls
                    .zip((newConstructor.delegatedConstructor as FirMultiDelegatedConstructorCall).delegatedConstructorCalls)) {
                    val calleeReferenceForExessiveDelegate = oldExcessiveDelegate.calleeReference
                    if (calleeReferenceForExessiveDelegate is FirSuperReference) {
                        (newExcessiveDelegate.calleeReference as? FirSuperReference)
                            ?.replaceSuperTypeRef(calleeReferenceForExessiveDelegate.superTypeRef)
                    }
                }
            } else {
                val calleeReference = delegatedConstructor?.calleeReference
                if (calleeReference is FirSuperReference) {
                    (newConstructor.delegatedConstructor?.calleeReference as? FirSuperReference)?.replaceSuperTypeRef(calleeReference.superTypeRef)
                }
            }
            return newConstructor
        }

        override fun visitPrimaryConstructor(constructor: KtPrimaryConstructor, data: FirElement?): FirElement =
            processPrimaryConstructor(constructor.getContainingClassOrObject(), constructor)

        override fun visitEnumEntry(enumEntry: KtEnumEntry, data: FirElement?): FirElement {
            val owner = containingClass ?: errorWithAttachment("Enum entry outside of class") {
                withPsiEntry("enumEntry", enumEntry, baseSession.llFirModuleData.ktModule)
                withPsiEntry("containingClassPsi", enumEntry.containingClassOrObject)
                withFirEntry("originalDeclaration", originalDeclaration)
            }

            val classOrObject = owner.psi as KtClassOrObject
            val primaryConstructor = classOrObject.primaryConstructor
            val ownerClassHasDefaultConstructor =
                primaryConstructor?.valueParameters?.isEmpty() ?: classOrObject.secondaryConstructors.let { constructors ->
                    constructors.isEmpty() || constructors.any { it.valueParameters.isEmpty() }
                }
            val typeParameters = mutableListOf<FirTypeParameterRef>()
            context.appendOuterTypeParameters(ignoreLastLevel = false, typeParameters)
            val selfType = classOrObject.toDelegatedSelfType(typeParameters, owner.symbol)
            return enumEntry.toFirEnumEntry(selfType, ownerClassHasDefaultConstructor)
        }

        fun processField(classOrObject: KtClassOrObject, originalDeclaration: FirField): FirField? {
            var index = 0
            classOrObject.superTypeListEntries.forEach { superTypeListEntry ->
                if (superTypeListEntry is KtDelegatedSuperTypeEntry) {
                    val expectedName = NameUtils.delegateFieldName(index)
                    if (originalDeclaration.name == expectedName) {
                        return buildFieldForSupertypeDelegate(superTypeListEntry, originalDeclaration.returnTypeRef, index)
                    }

                    index++
                }
            }
            return null
        }

        override fun visitScript(script: KtScript, data: FirElement?): FirElement {
            val sourceFile = KtPsiSourceFile(data?.psi?.containingFile as? KtFile ?: script.containingKtFile)
            // TODO(KT-73847): looks like we may loose the implicit imports here, find out whether and how the file could be configured too
            return convertScriptOrSnippets(declaration = script, sourceFile = sourceFile, fileBuilder = null)
        }
    }

    /**
     * Restores the context of the containing declarations from the rest of the designation path, and then builds [declarationToBuild].
     *
     * A companion block isn't a declaration, so the path doesn't have it. If [originalDeclaration] is a member of a companion block,
     * the builder enters the block right before building [declarationToBuild], as [PsiRawFirBuilder] does when it builds the file.
     */
    private fun moveNext(iterator: Iterator<FirDeclaration>, containingDeclaration: FirDeclaration?): FirDeclaration {
        if (!iterator.hasNext()) {
            return if ((originalDeclaration as? FirCallableDeclaration)?.isCompanionBlockMember == true) {
                context.withCompanionBlock { buildDeclaration(containingDeclaration) }
            } else {
                buildDeclaration(containingDeclaration)
            }
        }

        val parent = iterator.next()
        if (parent !is FirRegularClass) return moveNext(iterator, containingDeclaration = parent)

        val psi = parent.psi
        val typeParameters = when (psi) {
            // Own type parameters without the `FirOuterClassTypeParameterRef`s of an inner class.
            // Unlike the PSI count, this includes the ones synthesized for undeclared constraint names
            is KtClassOrObject -> parent.typeParameters.filterIsInstance<FirTypeParameter>()
            else -> errorWithFirSpecificEntries(
                message = "Expected ${KtClassOrObject::class.simpleName} is not found",
                fir = parent,
                psi = psi,
            )
        }

        context.withChildClassName(parent.name, isExpect = parent.isExpect) {
            context.withCapturedTypeParameters(
                status = parent.isInner,
                declarationSource = null,
                currentFirTypeParameters = typeParameters,
            ) {
                registerSelfType(psi.toDelegatedSelfType(parent))
                return moveNext(iterator, parent)
            }
        }
    }

    private fun buildDeclaration(containingDeclaration: FirDeclaration?): FirDeclaration {
        val containingClass = containingDeclaration as? FirRegularClass
        val visitor = VisitorWithReplacement(containingClass)
        return when (declarationToBuild) {
            is KtProperty -> {
                val ownerSymbol = containingClass?.symbol
                visitor.convertProperty(declarationToBuild, ownerSymbol)
            }
            is KtConstructor<*> -> {
                if (containingClass == null) {
                    // Constructor outside of class, syntax error, we should not do anything
                    originalDeclaration
                } else {
                    visitor.convertElement(declarationToBuild, originalDeclaration)
                }
            }
            is KtClassOrObject -> {
                when (originalDeclaration) {
                    is FirConstructor -> visitor.processPrimaryConstructor(declarationToBuild, null)
                    is FirField -> visitor.processField(declarationToBuild, originalDeclaration)
                    else -> visitor.convertElement(declarationToBuild, originalDeclaration)
                }
            }
            is KtDestructuringDeclaration -> visitor.convertDestructuringDeclaration(declarationToBuild, containingDeclaration)
            is KtDestructuringDeclarationEntry -> visitor.convertDestructuringDeclarationEntry(declarationToBuild)
            is KtCodeFragment -> {
                val firFile = visitor.convertElement(declarationToBuild, originalDeclaration) as FirFile
                firFile.codeFragment
            }
            is KtAnonymousInitializer -> {
                requireWithAttachment(containingDeclaration != null, { "Containing declaration is null" }) {
                    withPsiEntry("elementToBuild.txt", declarationToBuild)
                }
                visitor.convertAnonymousInitializer(declarationToBuild, containingDeclaration)
            }
            else -> visitor.convertElement(declarationToBuild, originalDeclaration)
        } as FirDeclaration
    }

    private fun PsiElement.toDelegatedSelfType(firClass: FirRegularClass): FirResolvedTypeRef =
        toDelegatedSelfType(firClass.typeParameters, firClass.symbol)

    private data class ConstructorConversionParams(
        val superTypeCallEntry: KtSuperTypeCallEntry?,
        val selfType: FirTypeRef,
        val typeParameters: List<FirTypeParameterRef>,
        val allSuperTypeCallEntries: List<KtSuperTypeCallEntry>,
    )
}
