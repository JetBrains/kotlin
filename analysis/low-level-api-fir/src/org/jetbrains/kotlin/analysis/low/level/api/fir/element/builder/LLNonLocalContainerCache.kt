/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.impl.source.tree.LeafElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.LLFirDeclarationModificationService
import org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve.elementCanBeLazilyResolved
import org.jetbrains.kotlin.psi.KtElement
import java.lang.ref.WeakReference

/**
 * A cached [getNonLocalContainingOrThisElement] for the PSI elements of the files of a module.
 *
 * The cache keeps the closest lazily resolvable element of a PSI element, which doesn't depend on the predicate. If that element doesn't
 * match the predicate, the lookup continues from its parent, which is cached as well.
 *
 * The cached element is kept in the user data of the PSI element, so it lives no longer than the PSI. It is valid only for the cache which
 * computed it, which lives as long as the module session, and only until the next in-block or out-of-block modification, as both may move
 * PSI to another container (e.g., an existing node added to another body).
 *
 * As the modification count is incremented only after the locality of a modification is detected, the cache must not be used to detect
 * it.
 */
internal class LLNonLocalContainerCache(project: Project) {
    private val modificationService = LLFirDeclarationModificationService.getInstance(project)

    /**
     * Returns the same element as [getNonLocalContainingOrThisElement] for the given [element] and [predicate].
     */
    fun getNonLocalContainingOrThisElement(element: PsiElement, predicate: (KtElement) -> Boolean): KtElement? {
        // Modifications happen under the write lock, so the count doesn't change during a lookup
        val codeModificationCount = modificationService.codeModificationCount

        var current: PsiElement = element
        while (true) {
            val candidate = getClosestLazilyResolvableElement(current, codeModificationCount) ?: return null
            if (predicate(candidate)) {
                return candidate
            }

            // The walk up the PSI tree stops at the file
            if (candidate is PsiFile) {
                return null
            }

            current = candidate.parent ?: return null
        }
    }

    /**
     * Returns the closest lazily resolvable [KtElement] among [element] and its parents up to the file.
     *
     * The result is cached for every composite element on the walk up the PSI tree, and a walk stops at the first element with a cached
     * result. So a pass over all elements of a file walks over each element only once. Leaves are not cached: they are the majority of
     * the elements, and the walk from a leaf stops at its parent.
     */
    private fun getClosestLazilyResolvableElement(element: PsiElement, codeModificationCount: Long): KtElement? {
        val walkedElements = mutableListOf<PsiElement>()
        var current: PsiElement? = element
        var result: KtElement? = null
        var foundCachedElement: CachedElement? = null

        while (current != null) {
            val cachedElement = current.getUserData(CLOSEST_LAZILY_RESOLVABLE_ELEMENT)
            if (cachedElement != null && cachedElement.isComputedBy(this, codeModificationCount)) {
                val elementReference = cachedElement.elementReference
                val closestElement = elementReference?.get()
                if (elementReference == null || closestElement != null) {
                    result = closestElement
                    foundCachedElement = cachedElement
                    break
                }
            }

            if (current !is LeafElement) {
                walkedElements += current
            }

            if (current is KtElement && elementCanBeLazilyResolved(current)) {
                result = current
                break
            }

            current = if (current is PsiFile) null else current.parent
        }

        if (walkedElements.isNotEmpty()) {
            // The walked elements share the found entry, as they have the same closest lazily resolvable element
            val cachedElement = foundCachedElement ?: CachedElement(this, codeModificationCount, result)
            // Top-down, so that concurrent walks over overlapping subtrees meet and reuse the shared entry of an upper element sooner
            for (walkedElement in walkedElements.asReversed()) {
                walkedElement.putUserData(CLOSEST_LAZILY_RESOLVABLE_ELEMENT, cachedElement)
            }
        }

        return result
    }

    /**
     * The closest lazily resolvable element of a PSI element (`null` if there is none), computed by [cache] at the
     * [codeModificationCount].
     */
    private class CachedElement(
        private val cache: LLNonLocalContainerCache,
        private val codeModificationCount: Long,
        element: KtElement?,
    ) {
        /**
         * The element is referenced weakly, so that an outdated entry of PSI moved to another container doesn't keep the old container
         * alive after it is removed. The element of an entry which is still valid is a parent of the PSI element holding the entry.
         */
        val elementReference: WeakReference<KtElement>? = element?.let(::WeakReference)

        fun isComputedBy(cache: LLNonLocalContainerCache, codeModificationCount: Long): Boolean =
            this.cache === cache && this.codeModificationCount == codeModificationCount
    }

    private companion object {
        val CLOSEST_LAZILY_RESOLVABLE_ELEMENT: Key<CachedElement> = Key.create("CLOSEST_LAZILY_RESOLVABLE_ELEMENT")
    }
}
