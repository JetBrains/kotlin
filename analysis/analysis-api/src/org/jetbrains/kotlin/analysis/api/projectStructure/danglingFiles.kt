/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.projectStructure

import com.intellij.openapi.util.Key
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.psi.*

/**
 * Specifies how references to non-local declarations in dangling files should be resolved.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public enum class KaDanglingFileResolutionMode {
    /**
     * Resolve first to declarations in the dangling file and delegate to the original file or module only when needed.
     */
    PREFER_SELF,

    /**
     * Resolve only to declarations in the original file or module by default. Ignore all non-local declarations in the dangling file during
     * resolution. The mode is only supported for single-file dangling file modules.
     *
     * If a declaration from the dangling file is explicitly requested through the Analysis API, it will be resolved from the dangling file.
     * [IGNORE_SELF] only affects declarations which are internally resolved in the course of an analysis request, for example when getting
     * the type of an expression or resolving a call.
     *
     * The mode is offered for optimization purposes, as it removes the need to re-analyze the declarations in the dangling file and instead
     * reuses the (possibly) resolved declarations from the original file.
     */
    IGNORE_SELF
}

private val CONTEXT_MODULE_KEY = Key.create<KaModule>("CONTEXT_MODULE")

/**
 * A context module against which analysis of this in-memory file should be performed. It can only be specified for an in-memory file.
 *
 * Normally, the context module is determined automatically from a context element or an original file. This property can be used to specify
 * the context module explicitly in certain cases.
 *
 * [contextModule] cannot be specified for a code fragment. The context module of the code fragment must be determined by the context
 * element. It is the essence of a code fragment to be analyzed in the context of another element, and this behavior should not be
 * overridden.
 *
 * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
 */
@KaExperimentalApi
public var KtFile.contextModule: KaModule?
    get() = getUserData(CONTEXT_MODULE_KEY)
    set(value) {
        require(this !is KtCodeFragment) { "'contextModule' cannot be set for code fragments" }

        val virtualFile = this.virtualFile
        if (virtualFile != null) {
            require(virtualFile is LightVirtualFile) { "'contextModule' is only available for in-memory files" }
        }
        putUserData(CONTEXT_MODULE_KEY, value)
    }

/**
 * A context module against which analysis of this code fragment should be performed.
 *
 * [refinedContextModule] is a [KtCodeFragment]-tailored version of [KtFile.contextModule].
 *
 * Normally, the context module is taken from the [context element][PsiElement.getContext].
 * However, in some cases the code fragment needs to be analyzed in a refined environment.
 * Such as, the context element may be in the common module, while the code fragment is analyzed in its JVM counterpart.
 *
 * This is an advanced and rarely needed feature. Use it with caution.
 */
@KaImplementationDetail
public var KtCodeFragment.refinedContextModule: KaModule?
    get() = getUserData(CONTEXT_MODULE_KEY)
    set(value) = putUserData(CONTEXT_MODULE_KEY, value)

private val EXPLICIT_MODULE_KEY = Key.create<KaModule>("EXPLICIT_MODULE")

/**
 * A module to be used for analyzing the given file.
 * Currently, only [KaDanglingFileModule]s can be set as explicit modules.
 *
 * [explicitModule] can be useful for constructing dangling file modules consisting of more than one file:
 * 1. Create all in-memory files;
 * 2. Manually initiate a [KaDanglingFileModule], passing all created files.
 * 3. Set the newly created module as an [explicitModule] to all of the created files.
 *
 * Use with extreme care – [explicitModule] overrides all other configuration.
 * If you only need to provide the context module for an in-memory file, use [contextModule] instead.
 *
 * An explicit module can only be specified for an in-memory file.
 *
 * @since Kotlin 2.2 and IntelliJ IDEA 2025.1
 */
@KaExperimentalApi
public var KtFile.explicitModule: KaModule?
    get() = getUserData(EXPLICIT_MODULE_KEY)
    set(value) {
        @OptIn(KaPlatformInterface::class)
        require(value is KaDanglingFileModule) { "Only dangling file modules can be set as explicit modules" }

        val virtualFile = this.virtualFile
        if (virtualFile != null) {
            require(virtualFile is LightVirtualFile) { "'explicitModule' is only available for in-memory files" }
        }
        putUserData(EXPLICIT_MODULE_KEY, value)
    }

/**
 * The non-dangling module that represents the base context of the [KaDanglingFileModule], skipping any context modules which are themselves
 * [KaDanglingFileModule]s.
 *
 * When a dangling file is a code fragment, the dangling file module may itself have a dangling file module as a context.
 * [baseContextModule] can be used to find the non-dangling context at the base of the chain.
 *
 * @see KaDanglingFileModule.contextModule
 *
 * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
 */
@KaPlatformInterface
public val KaDanglingFileModule.baseContextModule: KaModule
    get() {
        var current: KaModule = this
        while (current is KaDanglingFileModule) {
            current = current.contextModule
        }
        return current
    }

/**
 * The [KaModule]'s [baseContextModule], or the module itself if it's not a [KaDanglingFileModule].
 *
 * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
 */
@KaPlatformInterface
public val KaModule.baseContextModuleOrSelf: KaModule
    get() = when (this) {
        is KaDanglingFileModule -> baseContextModule
        else -> this
    }

/**
 * Whether the [KtFile] is a *dangling* file.
 *
 * @see org.jetbrains.kotlin.analysis.api.session.analyzeCopy
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@OptIn(KaExperimentalApi::class)
public val KtFile.isDangling: Boolean
    get() = when {
        this is KtCodeFragment -> true
        contextModule != null -> true
        !isPhysical -> true
        copyOrigin != null -> true
        analysisContext != null -> true
        doNotAnalyze != null -> true
        else -> false
    }

/**
 * The original file if the given [PsiFile] is a file copy, or `null` otherwise.
 *
 * @since Kotlin 2.2 and IntelliJ IDEA 2025.1
 */
@KaExperimentalApi
public val PsiFile.copyOrigin: PsiFile?
    get() {
        return originalFile.takeUnless { it == this }
            ?: getUserData(PsiFileFactory.ORIGINAL_FILE)?.takeUnless { it == this }
    }

/**
 * Marks a dangling file as a transparent copy origin: its copies are analyzed in the same context as the file, instead of in the context
 * of the file itself.
 *
 * The file remains the [copyOrigin] of its copies, but analysis treats them as independent dangling files. In particular, they are always
 * analyzed in the [PREFER_SELF][KaDanglingFileResolutionMode.PREFER_SELF] mode.
 *
 * The key cannot be set for code fragments.
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@KaNonPublicApi
public val TRANSPARENT_COPY_ORIGIN_KEY: Key<Boolean> = Key.create("TRANSPARENT_COPY_ORIGIN")

/**
 * Whether the file is marked with the [TRANSPARENT_COPY_ORIGIN_KEY].
 */
@KaImplementationDetail
@OptIn(KaNonPublicApi::class)
public val KtFile.isTransparentCopyOrigin: Boolean
    get() {
        if (getUserData(TRANSPARENT_COPY_ORIGIN_KEY) != true) {
            return false
        }

        check(this !is KtCodeFragment) { "'TRANSPARENT_COPY_ORIGIN_KEY' cannot be set for code fragments" }
        return true
    }

/**
 * The resolution mode explicitly set for this dangling file, or `null` for files that are not dangling or if the mode was not set.
 *
 * Use the [analyzeCopy][org.jetbrains.kotlin.analysis.api.session.analyzeCopy] function for specifying the analysis mode. The effect is
 * thread-local by design, as the file might potentially be resolved concurrently in different threads.
 *
 * The resolution mode affects equality of [KaDanglingFileModule]s. For each resolution mode, a separate resolution module and session will
 * be created.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public val KtFile.danglingFileResolutionMode: KaDanglingFileResolutionMode?
    get() = danglingFileResolutionModeState?.get()

/**
 * Runs the [action] with a resolution mode being explicitly set for the dangling [file].
 *
 * Avoid using this function in client-side code. Use [analyzeCopy][org.jetbrains.kotlin.analysis.api.session.analyzeCopy] instead.
 */
@KaImplementationDetail
@OptIn(KaExperimentalApi::class)
public fun <R> withDanglingFileResolutionMode(file: KtFile, mode: KaDanglingFileResolutionMode, action: () -> R): R {
    require(file.isDangling) { "'withDanglingFileResolutionMode()' is only available to dangling files" }
    require(file.copyOrigin != null) { "'withDanglingFileResolutionMode()' is only available to file copies" }

    val modeState = getOrCreateDanglingFileResolutionModeState(file)

    val oldValue = modeState.get()
    try {
        modeState.set(mode)
        return action()
    } finally {
        modeState.set(oldValue)
    }
}

private fun getOrCreateDanglingFileResolutionModeState(file: KtFile): ThreadLocal<KaDanglingFileResolutionMode?> {
    synchronized(file) {
        val existingState = file.danglingFileResolutionModeState
        if (existingState != null) {
            return existingState
        }

        val newState = ThreadLocal<KaDanglingFileResolutionMode?>()
        file.danglingFileResolutionModeState = newState
        return newState
    }
}

private var KtFile.danglingFileResolutionModeState: ThreadLocal<KaDanglingFileResolutionMode?>?
        by UserDataProperty(Key.create("DANGLING_FILE_RESOLUTION_MODE"))
