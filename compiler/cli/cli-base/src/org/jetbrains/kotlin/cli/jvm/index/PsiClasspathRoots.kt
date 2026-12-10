/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import java.util.ArrayDeque

/**
 * The classpath roots added to the PSI Java view, through [registerRoot], each once and in the order they were added.
 *
 * With [deferRegistration], the roots are only collected until [ensureRegistered] is first called, i.e. until the first request of the PSI
 * Java view (a `KotlinCliJavaFileManagerImpl` lookup or `psiSearchScope`): adding a jar to the PSI view opens it through the VFS, which
 * the NIO root entries otherwise avoid. Roots added after that are registered at once. Until then, the project's library scope is
 * empty: a host that reads it directly, e.g. through `ProjectScope.getLibrariesScope`, `FileIndexFacade` or `PackageIndex`, has to
 * call `ensurePsiClasspathRootsRegistered` of `KotlinCoreEnvironment` or of `VfsBasedProjectEnvironment` first.
 */
class PsiClasspathRoots(
    deferRegistration: Boolean,
    private val registerRoot: (JvmClasspathRootId) -> Unit,
) {
    private val rootIds = LinkedHashSet<JvmClasspathRootId>()
    private val pendingRootIds = ArrayDeque<JvmClasspathRootId>()
    private var shouldRegister = !deferRegistration
    private var registrationInProgress = false

    @Volatile
    private var allRootsRegistered = !deferRegistration

    @Synchronized
    fun addRoots(rootIds: Iterable<JvmClasspathRootId>) {
        for (rootId in rootIds) {
            if (this.rootIds.add(rootId)) {
                allRootsRegistered = false
                pendingRootIds.addLast(rootId)
            }
        }
        if (shouldRegister) registerPendingRoots()
    }

    fun ensureRegistered() {
        if (allRootsRegistered) return
        synchronized(this) {
            shouldRegister = true
            registerPendingRoots()
        }
    }

    private fun registerPendingRoots() {
        if (registrationInProgress) return
        registrationInProgress = true
        try {
            while (pendingRootIds.isNotEmpty()) {
                val rootId = pendingRootIds.first()
                registerRoot(rootId)
                pendingRootIds.removeFirst()
            }
        } finally {
            registrationInProgress = false
            if (pendingRootIds.isEmpty()) allRootsRegistered = shouldRegister
        }
    }
}
