/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleHandle
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaProjectStructureBuilder
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

/**
 * A builder for one module of the project structure.
 *
 * [KaProjectStructureBuilderImpl.build] builds the modules in two passes, so that a module can depend on a module which is declared later,
 * including cyclically:
 *
 * 1. [build] creates the module and binds it to [handle]. The module gets this builder's dependency lists, which are still empty.
 * 2. [resolveDependencies] fills the dependency lists once all modules exist.
 */
internal abstract class KaModuleBuilderBase<M : KaModule>(
    val projectStructureBuilder: KaProjectStructureBuilderImpl,
    val handle: KaModuleHandleImpl<M>,
) : KaModuleBuilder {
    /**
     * A name of the module for exception attachments.
     */
    abstract val debugName: String

    /**
     * The defaults of the `projectStructure` call in which the module is declared.
     */
    protected val blockDefaults: KaProjectStructureBuilderImpl.BlockDefaults = projectStructureBuilder.blockDefaults

    private var explicitTargetPlatform: TargetPlatform? = null

    override var targetPlatform: TargetPlatform
        get() = explicitTargetPlatform ?: blockDefaults.targetPlatform
        set(value) {
            explicitTargetPlatform = value
        }

    // The dependencies as declared. They are resolved to modules in `resolveDependencies`.
    private val declaredRegularDependencies = mutableListOf<KaModuleHandle<KaModule>>()
    private val declaredDependsOnDependencies = mutableListOf<KaModuleHandle<KaModule>>()
    private val declaredFriendDependencies = mutableListOf<KaModuleHandle<KaModule>>()

    // The dependencies passed to the module. They are filled by `resolveDependencies`.
    protected val regularDependencies: MutableList<KaModule> = mutableListOf()
    protected val dependsOnDependencies: MutableList<KaModule> = mutableListOf()
    protected val friendDependencies: MutableList<KaModule> = mutableListOf()

    override fun regularDependency(module: KaModuleHandle<KaModule>) {
        declaredRegularDependencies.add(module)
    }

    override fun regularDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>) {
        regularDependency(projectStructureBuilder.module())
    }

    override fun dependsOnDependency(module: KaModuleHandle<KaModule>) {
        declaredDependsOnDependencies.add(module)
    }

    override fun dependsOnDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>) {
        dependsOnDependency(projectStructureBuilder.module())
    }

    override fun friendDependency(module: KaModuleHandle<KaModule>) {
        declaredFriendDependencies.add(module)
    }

    override fun friendDependency(module: KaProjectStructureBuilder.() -> KaModuleHandle<KaModule>) {
        friendDependency(projectStructureBuilder.module())
    }

    /**
     * Creates the module from the builder's settings. The module must use [regularDependencies], [dependsOnDependencies], and
     * [friendDependencies] as its dependency lists.
     */
    protected abstract fun createModule(): M

    fun build(): M {
        val module = createModule()
        handle.bind(module)
        return module
    }

    fun resolveDependencies() {
        declaredRegularDependencies.mapTo(regularDependencies, ::resolve)
        declaredDependsOnDependencies.mapTo(dependsOnDependencies, ::resolve)
        declaredFriendDependencies.mapTo(friendDependencies, ::resolve)
    }

    private fun resolve(dependency: KaModuleHandle<KaModule>): KaModule {
        val dependencyHandle = dependency.asImpl()
        requireWithAttachment(
            dependencyHandle.owner === projectStructureBuilder,
            { "A module depends on a module handle which is not declared in this project structure" },
        ) {
            withEntry("dependentModule", debugName)
            withEntry("dependencyHandle", dependencyHandle.toString())
        }
        requireWithAttachment(dependencyHandle !== handle, { "A module cannot depend on itself" }) {
            withEntry("module", debugName)
        }

        // All modules of the project structure are built before their dependencies are resolved.
        return checkNotNull(dependencyHandle.module)
    }
}
