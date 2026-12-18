/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.impl.ZipHandler
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtFileSystem

/**
 * A handle of the process-wide compiler runtime for a lifetime which may span several compilations, e.g. a build session or a
 * script/REPL state: the runtime itself is created or joined by [acquire].
 * [close] releases the open libraries [releaseOpenLibraries] and this handle; the runtime is disposed when nothing holds it any more,
 * unless `kotlin.environment.keepalive` is set.
 */
sealed interface CompilerRuntimeHandle : AutoCloseable {
    companion object {
        /** Keeps the process-wide compiler runtime alive until the returned handle is closed. */
        fun acquire(debugName: String): CompilerRuntimeHandle = CompilerRuntimeHandleImpl(debugName)

        /**
         * Releases the cached handles of the opened libraries (jar archives, the JDK runtime image).
         */
        @Suppress("UnstableApiUsage")
        fun releaseOpenLibraries() {
            ZipHandler.clearFileAccessorCache()
            @OptIn(CoreEnvironmentDeprecation::class)
            KotlinCoreApplicationEnvironment.instance?.apply {
                (jarFileSystem as? CoreJarFileSystem)?.clearHandlersCache()
                (jrtFileSystem as? CoreJrtFileSystem)?.clearRoots()
                idleCleanup()
            }
        }
    }
}

@CoreEnvironmentDeprecation
val CompilerRuntimeHandle.applicationEnvironment: KotlinCoreApplicationEnvironment
    get() = (this as CompilerRuntimeHandleImpl).applicationEnvironment

private class CompilerRuntimeHandleImpl(private val debugName: String) : CompilerRuntimeHandle {
    private val disposable = Disposer.newDisposable(debugName)
    private var environment: KotlinCoreApplicationEnvironment?

    init {
        setupIdeaStandaloneExecution()
        @OptIn(CoreEnvironmentDeprecation::class)
        environment = KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(disposable)
    }

    val applicationEnvironment: KotlinCoreApplicationEnvironment
        get() = synchronized(this) { environment ?: error("$debugName is closed") }

    override fun close() {
        synchronized(this) {
            if (environment == null) return
            environment = null
            CompilerRuntimeHandle.releaseOpenLibraries()
            Disposer.dispose(disposable)
        }
    }
}
