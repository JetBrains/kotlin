/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.extensions

import com.intellij.openapi.project.Project
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.KaSpiExtensionPoint
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinContentScopeRefiner
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinGlobalSearchScopeMergeStrategy
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.resolve.extensions.KaResolveExtension
import org.jetbrains.kotlin.analysis.api.resolve.extensions.KaResolveExtensionProvider
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentDsl
import kotlin.reflect.KClass

/**
 * Allows registering project-level extensions in
 * [KaEnvironmentBuilder.extensions][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.extensions].
 *
 * There are two kinds of extensions:
 *
 * - A **simple extension** consists of a single function. It is declared with a functional interface which extends
 *   [KaAnalysisApiExtension], so a lambda can be passed, for example, to [resolveExtensionProvider]. The functional interface is converted
 *   into the corresponding Analysis API extension.
 * - A **complex extension** consists of several functions or properties. It is declared by passing an implementation of the Analysis API
 *   extension interface itself, for example, to [contentScopeRefiner].
 *
 * Extensions are registered when the environment is built, in the order in which they are declared, after the extensions which the
 * Analysis API registers on its own. They stay registered until the environment is closed.
 *
 * #### Example
 *
 * ```
 * buildAnalysisEnvironment {
 *     extensions {
 *         resolveExtensionProvider { module ->
 *             if (module is KaSourceModule) listOf(MyResolveExtension(module)) else emptyList()
 *         }
 *         contentScopeRefiner(MyContentScopeRefiner())
 *     }
 * }
 * ```
 */
@KaExperimentalApi
@KaEnvironmentDsl
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaExtensionsBuilder {
    /**
     * Registers [provider] as a [KaResolveExtensionProvider], which provides [resolve extensions][KaResolveExtension] for the modules of
     * the environment.
     *
     * The requirements of [KaResolveExtensionProvider.provideExtensionsFor] apply to [ResolveExtensionProvider.provideExtensionsFor].
     */
    public fun resolveExtensionProvider(provider: ResolveExtensionProvider)

    /**
     * Registers [refiner] as a [KotlinContentScopeRefiner], which enlarges or restricts the
     * [content scopes][KaModule.contentScope] of the modules of the environment.
     */
    public fun contentScopeRefiner(refiner: KotlinContentScopeRefiner)

    /**
     * Registers [strategy] as a [KotlinGlobalSearchScopeMergeStrategy], which merges the [GlobalSearchScope]s of the [targetType] when the
     * Analysis API combines scopes.
     *
     * [targetType] becomes [KotlinGlobalSearchScopeMergeStrategy.targetType]: only scopes of this type are passed to [strategy].
     */
    public fun <T : Any> globalSearchScopeMergeStrategy(targetType: KClass<T>, strategy: GlobalSearchScopeMergeStrategy<T>)

    /**
     * The simple extension form of [KaResolveExtensionProvider], registered with [resolveExtensionProvider].
     */
    @KaSpi
    public fun interface ResolveExtensionProvider : KaAnalysisApiExtension {
        /**
         * Provides a list of [resolve extensions][KaResolveExtension] for the given [module], as described in
         * [KaResolveExtensionProvider.provideExtensionsFor].
         */
        @KaSpiExtensionPoint
        public fun provideExtensionsFor(module: KaModule): List<KaResolveExtension>
    }

    /**
     * The simple extension form of [KotlinGlobalSearchScopeMergeStrategy], registered with [globalSearchScopeMergeStrategy].
     */
    @KaSpi
    public fun interface GlobalSearchScopeMergeStrategy<T : Any> : KaAnalysisApiExtension {
        /**
         * Merges [scopes] of the target type into an optimized list of [GlobalSearchScope]s, as described in
         * [KotlinGlobalSearchScopeMergeStrategy.uniteScopes].
         */
        @KaSpiExtensionPoint
        public fun uniteScopes(scopes: List<T>, project: Project): List<GlobalSearchScope>
    }
}
