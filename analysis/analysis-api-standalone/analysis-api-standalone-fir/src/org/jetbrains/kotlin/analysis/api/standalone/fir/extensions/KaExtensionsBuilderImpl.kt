/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.extensions

import com.intellij.openapi.Disposable
import com.intellij.openapi.extensions.ExtensionPointName
import com.intellij.openapi.project.Project
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaSpiExtensionPoint
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinContentScopeRefiner
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinGlobalSearchScopeMergeStrategy
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.resolve.extensions.KaResolveExtension
import org.jetbrains.kotlin.analysis.api.resolve.extensions.KaResolveExtensionProvider
import org.jetbrains.kotlin.analysis.api.standalone.extensions.KaExtensionsBuilder
import kotlin.reflect.KClass

/**
 * Collects the declared extensions, which are registered in the project by [registerExtensions] when the environment is built.
 */
internal class KaExtensionsBuilderImpl : KaExtensionsBuilder {
    private val extensions: MutableList<DeclaredExtension<*>> = mutableListOf()

    override fun resolveExtensionProvider(provider: KaExtensionsBuilder.ResolveExtensionProvider) {
        declare(KaResolveExtensionProvider.EP_NAME, KaResolveExtensionProviderAdapter(provider))
    }

    override fun contentScopeRefiner(refiner: KotlinContentScopeRefiner) {
        declare(KotlinContentScopeRefiner.EP_NAME, refiner)
    }

    override fun <T : Any> globalSearchScopeMergeStrategy(
        targetType: KClass<T>,
        strategy: KaExtensionsBuilder.GlobalSearchScopeMergeStrategy<T>,
    ) {
        declare(KotlinGlobalSearchScopeMergeStrategy.EP_NAME, KotlinGlobalSearchScopeMergeStrategyAdapter(targetType, strategy))
    }

    private fun <T : Any> declare(extensionPointName: ExtensionPointName<T>, extension: T) {
        extensions.add(DeclaredExtension(extensionPointName, extension))
    }

    /**
     * Registers the declared extensions in the [project], in the order in which they were declared, until [disposable] is disposed.
     *
     * The extension points must already be registered in the [project].
     */
    fun registerExtensions(project: Project, disposable: Disposable) {
        extensions.forEach { it.register(project, disposable) }
    }

    private class DeclaredExtension<T : Any>(
        private val extensionPointName: ExtensionPointName<T>,
        private val extension: T,
    ) {
        // Standalone registers all of its extensions with a disposable, see `FirStandaloneServiceRegistrar`.
        @Suppress("TestOnlyProblems")
        fun register(project: Project, disposable: Disposable) {
            project.extensionArea.getExtensionPoint<T>(extensionPointName.name).registerExtension(extension, disposable)
        }
    }
}

/**
 * Converts the simple extension [provider] into a [KaResolveExtensionProvider].
 */
private class KaResolveExtensionProviderAdapter(
    private val provider: KaExtensionsBuilder.ResolveExtensionProvider,
) : KaResolveExtensionProvider() {
    @OptIn(KaSpiExtensionPoint::class)
    override fun provideExtensionsFor(module: KaModule): List<KaResolveExtension> {
        return provider.provideExtensionsFor(module)
    }
}

/**
 * Converts the simple extension [strategy] into a [KotlinGlobalSearchScopeMergeStrategy] for the [targetType].
 */
private class KotlinGlobalSearchScopeMergeStrategyAdapter<T : Any>(
    override val targetType: KClass<T>,
    private val strategy: KaExtensionsBuilder.GlobalSearchScopeMergeStrategy<T>,
) : KotlinGlobalSearchScopeMergeStrategy<T> {
    @OptIn(KaSpiExtensionPoint::class)
    override fun uniteScopes(scopes: List<T>, project: Project): List<GlobalSearchScope> {
        return strategy.uniteScopes(scopes, project)
    }
}
