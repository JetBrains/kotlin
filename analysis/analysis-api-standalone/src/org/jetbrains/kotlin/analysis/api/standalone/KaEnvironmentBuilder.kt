/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone

import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.standalone.extensions.KaExtensionsBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaProjectStructureBuilder

/**
 * The receiver of [buildAnalysisEnvironment], which declares the contents of a [KaEnvironment].
 */
@KaExperimentalApi
@KaEnvironmentDsl
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaEnvironmentBuilder {
    /**
     * The project of the environment under construction. It can be used to create PSI for the declarations of the environment.
     *
     * The project can't be analyzed until the environment is built.
     */
    public val project: Project

    /**
     * Declares modules of the environment in [init].
     *
     * [projectStructure] can be called several times. All calls contribute to the same project structure, so modules declared in different
     * calls can depend on each other. The defaults, such as [KaProjectStructureBuilder.defaultTargetPlatform], are local to each call.
     */
    public fun projectStructure(init: KaProjectStructureBuilder.() -> Unit)

    /**
     * Registers extensions of the environment's project in [init].
     *
     * [extensions] can be called several times. All calls contribute to the same environment, and the extensions are registered in the
     * order in which they are declared. See [KaExtensionsBuilder] for the available extensions.
     */
    public fun extensions(init: KaExtensionsBuilder.() -> Unit)

    /**
     * Enables a cache cleaner for the current session. It might attempt to drop internal caches to avoid memory issues.
     *
     * The cleaner is mostly designed for long-running workloads where analyze affects so many modules that cache size blows out of proportion.
     *
     * See [KT-70489](https://youtrack.jetbrains.com/issue/KT-70489) for more details.
     */
    public fun enableCacheCleaner()
}
