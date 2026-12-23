/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.internals.KaInternalsProvider

/**
 * A Standalone Analysis API environment that represents a read-only user-provided infrastructure required to run Analysis API.
 *
 * [KaEnvironment] is the main entity of the standalone Analysis API.
 * Users are expected to set it up through [buildAnalysisEnvironment] and
 * then use [sourceModulesWithFiles] or [allModules] as anchors for calling the
 * [analyze][org.jetbrains.kotlin.analysis.api.session.analyze] entrypoint.
 *
 * The lifetime management is done through the [AutoCloseable] interface.
 * [KaEnvironment.close] disposes the project and releases all resources.
 * It's recommended to use [KaEnvironment] in a [use] block,
 * which automatically closes the environment when the block ends.
 * Otherwise, the environment must be closed manually by the user.
 *
 * #### Example
 *
 * ```
 * val mainModule = KaModuleHandle.new<KaSourceModule>()
 *
 * buildAnalysisEnvironment {
 *     projectStructure {
 *         val jdk = libraryModule("JDK") {
 *             jdkRoot(jdkHome)
 *         }
 *         sourceModule("main", mainModule) {
 *             sourceRoot(sourcesPath)
 *             regularDependency(jdk)
 *         }
 *     }
 * }.use { environment ->
 *     for (file in environment.sourceModulesWithFiles.getValue(mainModule.module!!)) {
 *         // Analyze the file.
 *     }
 * }
 * ```
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaEnvironment : AutoCloseable {
    /**
     * The project of the environment. It must not be used after the environment is [closed][close].
     */
    public val project: Project

    /**
     * All modules of the environment, in the order in which they were declared.
     *
     * The list doesn't contain the modules which the Analysis API creates on its own, such as the built-ins module or
     * not-under-content-root modules.
     */
    public val allModules: List<KaModule>

    /**
     * The source modules of [allModules], each with its source files, sorted by path.
     */
    public val sourceModulesWithFiles: Map<KaSourceModule, List<PsiFile>>

    /**
     * The IntelliJ core application environment of the [project], which provides its file systems and other internals.
     */
    @KaImplementationDetail
    public val coreApplicationEnvironment: CoreApplicationEnvironment

    /**
     * Disposes the [project] of the environment. Afterward, the environment's modules and PSI must not be used anymore.
     *
     * Calling [close] more than once has no effect.
     */
    abstract override fun close()
}

/**
 * Builds a [KaEnvironment] using the [init] block.
 *
 * The modules are only created after [init] returns. Because of this, a module can depend on a module which is declared after it, including
 * cyclically. The modules are then available through their
 * [module handles][org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleHandle].
 *
 * The caller owns the returned environment and has to [close][KaEnvironment.close] it.
 *
 * If [init] or building the environment throws an exception, the partially built environment is disposed, and the module handles declared
 * in it are reset, so they can be declared again in another environment.
 *
 * @throws IllegalArgumentException if the declared project structure is invalid, for example, if a module depends on a module handle
 *  which isn't declared in this environment.
 */
@KaExperimentalApi
public fun buildAnalysisEnvironment(init: KaEnvironmentBuilder.() -> Unit = {}): KaEnvironment {
    return KaInternalsProvider.instance.buildEnvironment(init)
}
