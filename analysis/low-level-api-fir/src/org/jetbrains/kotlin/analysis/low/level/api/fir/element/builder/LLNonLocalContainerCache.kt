/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.impl.source.tree.LeafElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.LLFirDeclarationModificationService
import org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve.elementCanBeLazilyResolved
import org.jetbrains.kotlin.psi.KtElement

/**
 * A cached [getNonLocalContainingOrThisElement] for the PSI elements of the files of a module.
 *
 * The cache keeps the closest lazily resolvable element of a PSI element, which doesn't depend on the predicate. If that element doesn't
 * match the predicate, the lookup continues from its parent, which is cached as well.
 *
 * The cache lives as long as the module session. An out-of-block modification, which may move PSI to another container, invalidates the
 * session, and the cache with it. An in-block modification may move PSI as well (e.g., an existing node added to another body), so the
 * cache is cleared on the first access after one. The keys are weak, so the replaced PSI doesn't stay in the cache.
 *
 * As the cache is cleared only after the locality of a modification is detected, it must not be used to detect it.
 */
internal class LLNonLocalContainerCache(project: Project) {
    private val modificationService = LLFirDeclarationModificationService.getInstance(project)

    /**
     * The [LLFirDeclarationModificationService.inBlockModificationCount] the cached elements were computed at.
     */
    @Volatile
    private var inBlockModificationCount: Long = modificationService.inBlockModificationCount

    /**
     * The closest lazily resolvable elements of composite PSI elements, with [NoElement] standing for no such element.
     */
    private val closestLazilyResolvableElements: Cache<PsiElement, Any> = Caffeine.newBuilder()
        .weakKeys()
        .maximumSize(MAXIMUM_SIZE)
        .executor(Runnable::run)
        .build()

    /**
     * Returns the same element as [getNonLocalContainingOrThisElement] for the given [element] and [predicate].
     */
    fun getNonLocalContainingOrThisElement(element: PsiElement, predicate: (KtElement) -> Boolean): KtElement? {
        dropOutdatedElements()

        var candidate = getClosestLazilyResolvableElement(element)
        while (candidate != null && !predicate(candidate)) {
            // The walk up the PSI tree stops at the file
            if (candidate is PsiFile) {
                return null
            }

            val parent = candidate.parent ?: return null
            candidate = getClosestLazilyResolvableElement(parent)
        }

        return candidate
    }

    /**
     * Clears the cache after an in-block modification. Modifications happen under the write lock, so no lookup runs concurrently with
     * one, and every lookup after it sees the new count.
     */
    private fun dropOutdatedElements() {
        val currentCount = modificationService.inBlockModificationCount
        if (currentCount != inBlockModificationCount) {
            closestLazilyResolvableElements.invalidateAll()
            inBlockModificationCount = currentCount
        }
    }

    /**
     * Returns the closest lazily resolvable [KtElement] among [element] and its parents up to the file.
     *
     * The result is cached for every composite element on the walk up the PSI tree, and a walk stops at the first element with a cached
     * result. So a pass over all elements of a file walks over each element only once. Leaves are not cached: they are the majority of
     * the elements, and the walk from a leaf stops at its parent.
     */
    private fun getClosestLazilyResolvableElement(element: PsiElement): KtElement? {
        val walkedElements = mutableListOf<PsiElement>()
        var current: PsiElement? = element
        var result: Any = NoElement

        while (current != null) {
            val cachedResult = closestLazilyResolvableElements.getIfPresent(current)
            if (cachedResult != null) {
                result = cachedResult
                break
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

        for (walkedElement in walkedElements) {
            closestLazilyResolvableElements.put(walkedElement, result)
        }

        return result as? KtElement
    }

    private object NoElement

    private companion object {
        /**
         * A highlighting pass over a large file (~4000 lines) caches about 20k elements.
         */
        const val MAXIMUM_SIZE = 100_000L
    }
}
