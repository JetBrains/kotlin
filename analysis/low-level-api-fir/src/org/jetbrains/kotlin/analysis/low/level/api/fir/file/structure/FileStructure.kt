/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirModuleResolveComponents
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.DiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLDiagnostic
import org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics.LLFirDiagnosticVisitor
import org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics.fir.psi
import org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.isAutonomousElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve.elementCanBeLazilyResolved
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.*
import org.jetbrains.kotlin.fir.declarations.FirDanglingModifierList
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.isAncestor
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry
import java.util.concurrent.ConcurrentHashMap

/**
 * Aggregates [KT][KtElement] -> [FIR][org.jetbrains.kotlin.fir.FirElement] mappings and diagnostics for the associated [KtFile].
 *
 * For every [KtFile] we need a mapping for, we have a [FileStructure] which contains a tree-like structure of [FileStructureElement]s.
 *
 * When we want to get a `KT -> FIR` mapping,
 * we [getOrPut][getStructureElementFor] a [FileStructureElement] for the closest non-local element (usually a declaration)
 * which contains the requested [KtElement].
 *
 * Some [FileStructureElement]s can be invalidated in case of an in-block PSI modification.
 * See [invalidateElement] and [LLFirDeclarationModificationService] for details.
 *
 * The mapping is an optimization to avoid searching for the associated [FirElement][org.jetbrains.kotlin.fir.FirElement]
 * by a [KtElement], as it requires a deep traversal through the main element of [FileStructureElement].
 *
 * @see org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.FirElementBuilder
 * @see FileStructureElement
 * @see LLFirDeclarationModificationService
 */
internal class FileStructure private constructor(
    private val ktFile: KtFile,
    private val firFile: FirFile,
    private val moduleComponents: LLFirModuleResolveComponents,
) {
    companion object {
        fun build(
            ktFile: KtFile,
            moduleComponents: LLFirModuleResolveComponents,
        ): FileStructure {
            val firFile = moduleComponents.firFileBuilder.buildRawFirFileWithCaching(ktFile)
            return FileStructure(ktFile, firFile, moduleComponents)
        }
    }

    private val firProvider = firFile.moduleData.session.firProvider

    /**
     * Returns [KtElement] which will be used inside [getStructureElementFor].
     * `null` means that [KtElement.containingKtFile] will be used instead.
     *
     * The container is looked up in the [cache][org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.LLNonLocalContainerCache]
     * of the module, which in-block and out-of-block modifications make outdated.
     */
    private fun findNonLocalContainer(element: PsiElement): KtElement? {
        return moduleComponents.nonLocalContainerCache.getNonLocalContainingOrThisElement(element, KtElement::isAutonomousElement)
    }

    private val structureElements = ConcurrentHashMap<KtElement, FileStructureElement>()

    /**
     * Must be called only under write-lock.
     *
     * This method is responsible for "invalidation" of re-analyzable declarations.
     *
     * @see LLFirDeclarationModificationService
     * @see getNonLocalReanalyzableContainingDeclaration
     */
    fun invalidateElement(element: KtElement) {
        val container = getContainerKtElement(element, findNonLocalContainer(element))
        structureElements.remove(container)
    }

    /**
     * @return [FileStructureElement] for the closest non-local element which contains this [element].
     */
    fun getStructureElementFor(
        element: KtElement,
        nonLocalContainer: KtElement? = findNonLocalContainer(element),
    ): FileStructureElement {
        val container = getContainerKtElement(element, nonLocalContainer)
        return getStructureElementForContainer(container)
    }

    private fun getStructureElementForContainer(container: KtElement): FileStructureElement {
        return structureElements.getOrPut(container) { createStructureElement(container) }
    }

    private fun structureElementForOrNull(element: KtElement): FileStructureElement? {
        checkCanceled()
        return LLFirDiagnosticVisitor.suppressAndLogExceptions {
            getStructureElementFor(element)
        }
    }

    private fun structureElementForContainerOrNull(container: KtElement): FileStructureElement? {
        checkCanceled()
        return LLFirDiagnosticVisitor.suppressAndLogExceptions {
            getStructureElementForContainer(container)
        }
    }

    /**
     * Returns the [non-local container][findNonLocalContainer] of [element], or the [ktFile] if there is none.
     */
    private fun nonLocalContainerOrFile(element: PsiElement): KtElement = findNonLocalContainer(element) ?: ktFile

    private fun getContainerKtElement(element: PsiElement, nonLocalContainer: KtElement?): KtElement {
        return getStructureKtElement(element, nonLocalContainer) ?: element.containingFile as KtFile
    }

    private fun getStructureKtElement(element: PsiElement, nonLocalContainer: KtElement?): KtElement? {
        val container = if (nonLocalContainer?.isAutonomousElement == true)
            nonLocalContainer
        else {
            nonLocalContainer?.let(::findNonLocalContainer)
        }

        val resultedContainer = when {
            container is KtClassOrObject && container.isPartOfSuperClassCall(element) -> {
                container.primaryConstructor
            }
            else -> null
        }

        return resultedContainer ?: container
    }

    private fun KtClassOrObject.isPartOfSuperClassCall(element: PsiElement): Boolean {
        for (entry in superTypeListEntries) {
            if (entry !is KtSuperTypeCallEntry) continue

            // the structure element for `KtTypeReference` inside the super class call is a class declaration and not a primary constructor
            val typeReferenceIsAncestor = entry.calleeExpression.typeReference?.isAncestor(element, strict = false) == true
            if (typeReferenceIsAncestor) return false

            // the structure element for `KtSuperTypeCallEntry` is a primary constructor
            if (entry.isAncestor(element, strict = false)) return true
        }

        return false
    }

    /**
     * Returns the non-local container of the non-local [container], or `null` for the [KtFile], which is the outermost container.
     *
     * The super type call redirection is only relevant for the requested element: a container of a container is always found by walking
     * the parents up, so [getContainerKtElement] is not needed here.
     */
    private fun containerOf(container: KtElement): KtElement? {
        if (container is KtFile) {
            return null
        }

        return nonLocalContainerOrFile(container.parent)
    }

    /**
     * Returns those containers of the [closestContainer] of [element] whose [FileStructureElement]s may own diagnostics reported on
     * [element] or inside it, from the innermost to the outermost one. The [closestContainer] itself is not included.
     *
     * A diagnostic is not necessarily owned by the structure element of the closest non-local container of the element it is reported on:
     *
     * - Container checkers report diagnostics on their members. `MUST_BE_INITIALIZED`, for instance, is reported on a property by the
     *   containing file or class, as only the container has the control flow graph the check is based on.
     * - Control flow checkers only run on non-nested control flow graphs. A constructor, an initializer block and a property initializer are
     *   all a part of the container's graph, so diagnostics reported inside them (`UNREACHABLE_CODE`, for instance) belong to the container
     *   as well, no matter how deeply nested the reported element is.
     *
     * So the container of the [closestContainer] is an owner as well. A few container checkers reach one level deeper, which makes the next
     * container an owner too:
     *
     * - `CONFLICTING_OVERLOADS` of a constructor is reported on the constructor by the container of its class.
     * - The entries of a non-local destructuring declaration are checked as members of the container of the declaration
     *   (`REDECLARATION` on an entry, `TYPE_VARIANCE_CONFLICT_ERROR` on its type).
     * - The members of a companion object are checked by the class which owns it (`operator fun of` overloads, `INAPPLICABLE_JVM_FIELD`).
     *
     * No other checker reaches further, apart from the Parcelize checker of a sealed class (KT-93007), so a query never computes the
     * structure elements of the containers above (e.g., of the file for a member of a top-level class).
     *
     * Declarations nested in the [closestContainer] may own such diagnostics as well, see [coOwnersOf].
     *
     * @see getStructureElementFor
     */
    private fun outerContainersOf(element: PsiElement, closestContainer: KtElement): List<KtElement> {
        val container = containerOf(closestContainer) ?: return emptyList()
        val isCheckedByOuterContainer = when {
            container is KtObjectDeclaration && container.isCompanion() -> true
            closestContainer is KtDestructuringDeclarationEntry -> true
            else -> element === closestContainer && closestContainer is KtConstructor<*>
        }

        val outerContainer = if (isCheckedByOuterContainer) containerOf(container) else null
        return listOfNotNull(container, outerContainer)
    }

    /**
     * Returns the declarations nested in the [closestContainer] of [element] which may own diagnostics reported on [element] or inside
     * it. Such declarations reuse the PSI of their container in their own FIR:
     *
     * - The entries of a non-local destructuring declaration are initialized with `componentN` calls on the initializer of the
     *   declaration, so the diagnostics of these calls are reported on the initializer.
     * - The constructors of a class delegate to its supertypes, so they may report diagnostics on the class header: on a supertype
     *   reference, or on the class itself.
     *
     * Only lazily resolvable declarations are returned: the members of an enum entry body, such as an erroneous constructor, belong to the
     * structure element of the enum entry itself.
     *
     * @see outerContainersOf
     */
    private fun coOwnersOf(element: PsiElement, closestContainer: KtElement): List<KtElement> {
        val coOwners = when (closestContainer) {
            is KtDestructuringDeclaration -> closestContainer.entries
            is KtClassOrObject -> {
                // Diagnostics of the constructors never get into the class body, apart from the constructors themselves
                if (closestContainer.body?.isAncestor(element, strict = false) == true) emptyList() else closestContainer.allConstructors
            }

            else -> emptyList()
        }

        return coOwners.filter(::elementCanBeLazilyResolved)
    }

    /**
     * Returns diagnostics reported on [element] itself, but not on its children.
     *
     * Clients query the direct diagnostics of every PSI element of a file, so the owners of the diagnostics are looked up in the caches,
     * and the sequence is built without a coroutine.
     *
     * The closest container comes first, then its co-owners, and the outer containers come last. The owners are computed lazily, so a
     * consumer which stops early computes only the closest ones.
     *
     * @see outerContainersOf
     * @see coOwnersOf
     */
    fun directDiagnostics(element: PsiElement, filter: DiagnosticCheckerFilter): Sequence<LLDiagnostic> {
        val closestContainer = getContainerKtElement(element, nonLocalContainerOrFile(element))
        val owners = buildList {
            add(closestContainer)
            addAll(coOwnersOf(element, closestContainer))
            addAll(outerContainersOf(element, closestContainer))
        }

        return owners.asSequence().flatMap { owner ->
            ProgressManager.checkCanceled()
            getStructureElementForContainer(owner).diagnostics.directDiagnostics(filter, element)
        }
    }

    /**
     * Returns diagnostics reported on [element] and on all its children.
     *
     * Only [FileStructureElement]s which may contain diagnostics of the [element]'s subtree are computed, so requesting diagnostics for a
     * single declaration does not resolve the whole file.
     *
     * @see getStructureElementsFor
     */
    fun diagnostics(element: PsiElement, filter: DiagnosticCheckerFilter): Sequence<LLDiagnostic> = sequence {
        // A structure element of the whole file cannot contain diagnostics from the outside, so there is nothing to filter out.
        val isWholeFile = element is KtFile

        for (structureElement in getStructureElementsFor(element)) {
            ProgressManager.checkCanceled()

            for (llDiagnostic in structureElement.diagnostics.diagnostics(filter)) {
                // A structure element may cover a wider piece of code than the requested element, and it may even own diagnostics reported
                // outside its own declaration (e.g., a primary constructor element owns diagnostics of the super type call). So diagnostics
                // reported outside the element have to be dropped.
                if (isWholeFile || element.isAncestor(llDiagnostic.diagnostic.psi, strict = false)) {
                    yield(llDiagnostic)
                }
            }
        }
    }

    internal fun getAllStructureElements(): Collection<FileStructureElement> = getStructureElementsFor(ktFile).toList()

    /**
     * Returns all [FileStructureElement]s which may contain diagnostics reported on [element] or on its children: structure elements of all
     * declarations inside [element], of its [co-owners][coOwnersOf], of its closest container, and of the
     * [outer containers][outerContainersOf].
     *
     * The structure elements are computed lazily and in the post-order: the deepest declaration comes first and the [KtFile] last. A
     * consumer which stops early never computes the outer containers, which are the most expensive ones.
     *
     * Creating a structure element resolves its declaration, so this is the resolution order as well. It is intentionally bottom-up:
     * all nested declarations have to be fully resolved before the outer one (KT-65562).
     */
    private fun getStructureElementsFor(element: PsiElement): Sequence<FileStructureElement> {
        val closestContainer = getContainerKtElement(element, nonLocalContainerOrFile(element))

        val innerElements = collectInnerAnchorsFor(element, closestContainer)
            .asSequence()
            .mapNotNull(::structureElementForOrNull)

        // The co-owners are nested in the closest container, so they come before it
        val coOwnerElements = coOwnersOf(element, closestContainer)
            .asSequence()
            .mapNotNull(::structureElementForContainerOrNull)

        // The closest container comes right after everything nested in it, and its own containers follow
        val containerElements = (listOf(closestContainer) + outerContainersOf(element, closestContainer))
            .asSequence()
            .mapNotNull(::structureElementForContainerOrNull)

        // A single structure element may be reached through several anchors, and an outer container may repeat an inner one, as a super
        // type call anchors the primary constructor while its own container is the class.
        return (innerElements + coOwnerElements + containerElements).distinct()
    }

    /**
     * Collects elements inside [element] which anchor their own [FileStructureElement], in the post-order: an element comes after
     * everything nested in it.
     *
     * Nothing is collected if the [closestContainer] cannot have inner structure elements, as every declaration inside such a container is
     * local and thus belongs to the container itself. Apart from being an optimization, this avoids a pointless traversal over the whole
     * subtree of an arbitrary expression, which is the most common request.
     */
    private fun collectInnerAnchorsFor(element: PsiElement, closestContainer: KtElement): List<KtElement> {
        if (!closestContainer.canHaveInnerStructureElements) {
            return emptyList()
        }

        val anchors = mutableListOf<KtElement>()

        element.accept(object : KtVisitorVoid() {
            override fun visitElement(element: PsiElement) {
                element.acceptChildren(this)
            }

            override fun visitDeclaration(dcl: KtDeclaration) {
                // Go down only in the case of container declaration
                if (dcl.canHaveInnerStructureElements) {
                    dcl.acceptChildren(this)
                }

                anchors += dcl
            }

            override fun visitModifierList(list: KtModifierList) {
                if (elementCanBeLazilyResolved(list)) {
                    anchors += list
                }
            }

            /**
             * A super type call is split between two structure elements: the super class type reference belongs to the class, while the rest
             * of the call belongs to the primary constructor. The call is not a declaration, so it has to be anchored explicitly, and no
             * container of it can stand in: the primary constructor is a sibling of the super type list, not its parent.
             *
             * There is no need to go inside the call. The type reference half is covered by the class, which is a container of the call, and
             * every declaration inside an argument is local and thus belongs to the primary constructor anyway.
             *
             * @see getStructureKtElement
             */
            override fun visitSuperTypeCallEntry(call: KtSuperTypeCallEntry) {
                anchors += call
            }
        })

        return anchors
    }

    private fun createRootStructure(): RootStructureElement {
        val firFile = moduleComponents.firFileBuilder.buildRawFirFileWithCaching(ktFile)
        firFile.lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE.previous)
        return RootStructureElement(firFile, moduleComponents)
    }

    private fun createCodeFragmentStructure(): DeclarationStructureElement {
        val firCodeFragment = firFile.codeFragment
        firCodeFragment.lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE)
        return DeclarationStructureElement(firFile, firCodeFragment, moduleComponents)
    }

    private fun createDeclarationStructure(declaration: KtDeclaration): FileStructureElement {
        val firDeclaration = declaration.findSourceNonLocalFirDeclaration(firFile, firProvider)
        return FileElementFactory.createFileStructureElement(
            firDeclaration = firDeclaration,
            firFile = firFile,
            moduleComponents = moduleComponents
        )
    }

    private fun createDanglingModifierListStructure(container: KtModifierList): FileStructureElement {
        val firDanglingModifierList = container.findSourceByTraversingWholeTree(
            moduleComponents.firFileBuilder,
            firFile,
        ) as? FirDanglingModifierList ?: errorWithFirSpecificEntries("No dangling modifier found", psi = container)

        firDanglingModifierList.lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE)
        return DeclarationStructureElement(firFile, firDanglingModifierList, moduleComponents)
    }

    private fun createStructureElement(container: KtElement): FileStructureElement = when (container) {
        is KtCodeFragment -> createCodeFragmentStructure()
        is KtFile -> createRootStructure()
        is KtDeclaration -> createDeclarationStructure(container)
        is KtModifierList -> createDanglingModifierListStructure(container)
        else -> errorWithAttachment("Invalid container ${container::class}") {
            withPsiEntry("container", container)
        }
    }
}

/**
 * Whether the element may contain declarations which anchor their own [FileStructureElement].
 *
 * Only declarations directly nested in a file, a class, a script or a destructuring declaration can be resolved autonomously, and only a
 * file or a class body can hold a non-local dangling modifier list. So anything nested deeper – inside a function body, a property
 * initializer or an initializer block – is local and belongs to the structure element of the enclosing declaration.
 *
 * @see org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve.elementCanBeLazilyResolved
 */
private val KtElement.canHaveInnerStructureElements: Boolean
    get() = this is KtFile || this is KtClassOrObject || this is KtScript || this is KtDestructuringDeclaration
